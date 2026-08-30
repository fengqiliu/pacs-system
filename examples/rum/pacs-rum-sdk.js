/*!
 * pacs-rum-sdk —— 云 PACS 阅片器真实用户体验监控 SDK（参考实现骨架）
 *
 * 设计约束（见 docs/appendix/F-二期RUM与AI异常检测设计.md F.4 / F.8）
 *   1. 绝不影响阅片主流程：所有回调 try/catch 包裹，初始化失败静默降级；
 *   2. 默认全禁 + 显式白名单：URL 只上报路由模板，不采集页面标题、不采集 DOM；
 *   3. 体积 ≤ 15KB gzip，无第三方依赖；
 *   4. 支持远程 kill switch 与按租户灰度。
 *
 * 用法
 *   <script src="/static/pacs-rum-sdk.js" async></script>
 *   PacsRUM.init({ endpoint: '/rum/v1/collect', token: '<短期 token>',
 *                  ctx: { tenant: 'hosp-0312', campus: 'main', deptType: 'radiology' } });
 *
 *   // 阅片器在关键节点打点
 *   PacsRUM.mark('study_open', { modalityType: 'CT', studySizeBucket: '500-2000', prefetched: true });
 *   PacsRUM.mark('first_frame');                       // 首帧渲染完成
 *   PacsRUM.measure('ttfi', 'study_open', 'first_frame');
 *   PacsRUM.measure('study_load', 'study_open', 'all_series_ready');
 */
(function (global) {
  'use strict';

  /* ── 字段白名单：未列出的上下文键一律丢弃 ────────────────────────── */
  var CTX_WHITELIST = [
    'tenant', 'campus', 'deptType', 'workstationId',
    'modalityType', 'studySizeBucket', 'prefetched', 'viewerMode'
  ];

  /* ── 查询参数白名单：其余全部丢弃 ────────────────────────────────── */
  var QUERY_WHITELIST = ['view', 'layout', 'tab', 'lang'];

  /* ── 脱敏正则（与网关侧保持一致，网关是最后一道闸） ──────────────── */
  var SCRUB = [
    [/(\d+\.){3,}\d+/g, '<uid>'],            // DICOM UID
    [/\b\d{17}[\dXx]\b/g, '<id>'],           // 身份证
    [/\b1[3-9]\d{9}\b/g, '<phone>'],         // 手机号
    [/\b[A-Z]{0,3}\d{8,}\b/g, '<num>'],      // 就诊号/检查号
    [/[\w.+-]+@[\w-]+\.[\w.]+/g, '<email>'],
    [/(患者|姓名|name)\s*[:：=]\s*\S+/gi, '$1:<name>']
  ];

  var cfg = {
    endpoint: '', token: '', enabled: true,
    sampleInteraction: 0.2, samplePerf: 0.3,
    slowTtfiMs: 5000, batchSize: 20, flushMs: 10000,
    maxBuffer: 50, bufferTtlMs: 600000
  };

  var state = {
    ready: false,
    sessionId: null,
    ctx: {},
    queue: [],
    marks: {},
    sampled: { interaction: false, perf: false },
    slowSession: false,
    backoff: 0,
    timer: null
  };

  /* ── 工具 ────────────────────────────────────────────────────────── */
  function safe(fn) {
    return function () {
      try { return fn.apply(null, arguments); } catch (e) { /* 静默：监控绝不影响业务 */ }
    };
  }

  function scrub(text) {
    if (typeof text !== 'string') { return ''; }
    var out = text;
    for (var i = 0; i < SCRUB.length; i++) { out = out.replace(SCRUB[i][0], SCRUB[i][1]); }
    return out.slice(0, 200);
  }

  function uuid() {
    if (global.crypto && global.crypto.randomUUID) { return global.crypto.randomUUID(); }
    return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, function (c) {
      var r = (Math.random() * 16) | 0;
      return (c === 'x' ? r : ((r & 0x3) | 0x8)).toString(16);
    });
  }

  /* 路由模板化：/viewer/1.2.840.113619.2/series/7?studyUID=... → /viewer/:uid/series/:id?view=mpr */
  function routeTemplate(loc) {
    var parts = String(loc.pathname || '/').split('/').map(function (seg) {
      if (!seg) { return seg; }
      if (/^(\d+\.){2,}\d+$/.test(seg)) { return ':uid'; }
      if (/^[0-9a-f]{8}-[0-9a-f]{4}-/i.test(seg)) { return ':uuid'; }
      if (/\d/.test(seg) || seg.length > 24) { return ':id'; }
      return seg;
    });
    var kept = [];
    try {
      var sp = new URLSearchParams(loc.search || '');
      QUERY_WHITELIST.forEach(function (k) {
        var v = sp.get(k);
        if (v && /^[A-Za-z0-9_-]{1,16}$/.test(v)) { kept.push(k + '=' + v); }
      });
    } catch (e) { /* 老浏览器：直接丢弃查询串 */ }
    return parts.join('/') + (kept.length ? '?' + kept.join('&') : '');
  }

  function pickCtx(obj) {
    var out = {};
    if (!obj) { return out; }
    CTX_WHITELIST.forEach(function (k) {
      if (obj[k] === undefined || obj[k] === null) { return; }
      var v = obj[k];
      out[k] = typeof v === 'boolean' ? v : scrub(String(v)).slice(0, 64);
    });
    return out;
  }

  /* 会话级采样：同一会话的决定保持一致，保证事件可拼接 */
  function decide(rate) { return Math.random() < rate; }

  function env() {
    var gpu = '';
    try {
      var cv = document.createElement('canvas');
      var gl = cv.getContext('webgl') || cv.getContext('experimental-webgl');
      var dbg = gl && gl.getExtension('WEBGL_debug_renderer_info');
      if (dbg) { gpu = String(gl.getParameter(dbg.UNMASKED_RENDERER_WEBGL)).slice(0, 64); }
    } catch (e) { /* 部分浏览器禁用该扩展 */ }
    var conn = navigator.connection || {};
    return {
      ua: (navigator.userAgent || '').slice(0, 180),   // 仅用于解析浏览器/OS，网关侧解析后丢弃原串
      gpu: gpu,
      screenW: (global.screen || {}).width || 0,
      screenH: (global.screen || {}).height || 0,
      dpr: global.devicePixelRatio || 1,
      netType: conn.effectiveType || '',
      downlink: conn.downlink || 0
    };
  }

  /* ── 队列与上报 ──────────────────────────────────────────────────── */
  function push(evt) {
    if (!cfg.enabled || !state.ready) { return; }
    evt.t = Date.now();
    evt.sid = state.sessionId;
    state.queue.push(evt);
    if (state.queue.length >= cfg.batchSize) { flush(false); }
  }

  function payload(events) {
    return JSON.stringify({
      v: 1,
      sid: state.sessionId,
      ctx: state.ctx,
      env: state.env,
      route: state.route,
      clientTs: Date.now(),
      events: events
    });
  }

  function flush(isUnload) {
    if (!state.queue.length || state.backoff > Date.now()) { return; }
    var batch = state.queue.splice(0, state.queue.length);
    var body = payload(batch);
    var url = cfg.endpoint + '?tk=' + encodeURIComponent(cfg.token);
    var sent = false;
    try {
      if (isUnload && navigator.sendBeacon) {
        sent = navigator.sendBeacon(url, new Blob([body], { type: 'application/json' }));
      } else if (global.fetch) {
        fetch(url, { method: 'POST', body: body, keepalive: true, mode: 'cors',
                     headers: { 'Content-Type': 'application/json' } })
          .then(function (r) {
            if (r.status === 429) { state.backoff = Date.now() + 60000; }
          })
          .catch(function () { buffer(batch); });
        sent = true;
      }
    } catch (e) { sent = false; }
    if (!sent) { buffer(batch); }
  }

  /* 断网缓冲：上限 50 条 / TTL 10 分钟，超限丢最旧 —— 监控数据不值得挤占终端资源 */
  function buffer(batch) {
    try {
      var key = 'pacs_rum_buf';
      var old = JSON.parse(localStorage.getItem(key) || '[]');
      var now = Date.now();
      var merged = old.concat(batch)
        .filter(function (e) { return now - e.t < cfg.bufferTtlMs; })
        .slice(-cfg.maxBuffer);
      localStorage.setItem(key, JSON.stringify(merged));
    } catch (e) { /* 存储满或被禁用：直接丢弃 */ }
  }

  function drainBuffer() {
    try {
      var key = 'pacs_rum_buf';
      var buf = JSON.parse(localStorage.getItem(key) || '[]');
      localStorage.removeItem(key);
      if (buf.length) { state.queue = buf.concat(state.queue); }
    } catch (e) { /* ignore */ }
  }

  /* ── 观测器 ──────────────────────────────────────────────────────── */
  function observeVitals() {
    if (!global.PerformanceObserver || !state.sampled.perf) { return; }
    var types = { 'largest-contentful-paint': 'lcp', 'layout-shift': 'cls', 'event': 'inp' };
    Object.keys(types).forEach(function (type) {
      try {
        new PerformanceObserver(function (list) {
          var entries = list.getEntries();
          var worst = 0;
          for (var i = 0; i < entries.length; i++) {
            var e = entries[i];
            var v = type === 'layout-shift' ? (e.hadRecentInput ? 0 : e.value)
                  : type === 'event' ? (e.duration || 0)
                  : (e.startTime || 0);
            if (v > worst) { worst = v; }
          }
          if (worst > 0) { push({ e: 'vitals', m: types[type], v: Math.round(worst) }); }
        }).observe({ type: type, buffered: true });
      } catch (e) { /* 该浏览器不支持此类型 */ }
    });
  }

  /* 掉帧率：连续帧间隔 > 50ms 视为一次卡顿，按 30s 窗口汇总 */
  function observeJank() {
    if (!state.sampled.interaction || !global.requestAnimationFrame) { return; }
    var last = 0, frames = 0, janks = 0, windowStart = Date.now();
    function tick(ts) {
      if (last) {
        frames++;
        if (ts - last > 50) { janks++; }
      }
      last = ts;
      if (Date.now() - windowStart >= 30000) {
        if (frames > 30) {
          push({ e: 'interaction', m: 'jank_rate', v: Math.round((janks / frames) * 1000) / 10 });
        }
        frames = 0; janks = 0; windowStart = Date.now();
      }
      requestAnimationFrame(tick);
    }
    requestAnimationFrame(tick);
  }

  function observeErrors() {
    global.addEventListener('error', safe(function (ev) {
      // 只保留错误类型与位置，绝不上报页面内容
      push({
        e: 'error', m: 'js',
        name: scrub((ev.error && ev.error.name) || 'Error').slice(0, 40),
        msg: scrub(ev.message || ''),
        file: (String(ev.filename || '').split('/').pop() || '').slice(0, 60),
        line: ev.lineno || 0
      });
      state.slowSession = true;   // 含错误的会话补齐全量事件
    }), true);

    global.addEventListener('unhandledrejection', safe(function () {
      push({ e: 'error', m: 'promise' });
    }));

    // 阅片器最典型的崩溃前兆
    global.addEventListener('webglcontextlost', safe(function () {
      push({ e: 'error', m: 'webgl_lost' });
    }), true);
  }

  /* ── 公开 API ────────────────────────────────────────────────────── */
  var API = {
    init: safe(function (options) {
      Object.keys(options || {}).forEach(function (k) { cfg[k] = options[k]; });
      if (!cfg.endpoint || cfg.enabled === false) { return; }

      state.sessionId = uuid();
      state.ctx = pickCtx(options && options.ctx);
      state.env = env();
      state.route = routeTemplate(global.location || {});
      state.sampled.interaction = decide(cfg.sampleInteraction);
      state.sampled.perf = decide(cfg.samplePerf);
      state.ready = true;

      drainBuffer();
      observeVitals();
      observeJank();
      observeErrors();

      state.timer = setInterval(safe(function () { flush(false); }), cfg.flushMs);
      global.addEventListener('visibilitychange', safe(function () {
        if (document.visibilityState === 'hidden') { flush(true); }
      }));
      global.addEventListener('pagehide', safe(function () { flush(true); }));
    }),

    /** 打点。study_open 等关键业务动作 100% 采集。 */
    mark: safe(function (name, ctx) {
      state.marks[name] = (global.performance && performance.now()) || Date.now();
      if (ctx) { state.ctx = Object.assign({}, state.ctx, pickCtx(ctx)); }
      if (name === 'study_open') { push({ e: 'study_open', m: 'open', v: 1 }); }
    }),

    /** 计算两个 mark 之间的耗时并上报。 */
    measure: safe(function (metric, startMark, endMark) {
      var a = state.marks[startMark], b = state.marks[endMark];
      if (a === undefined) { return; }
      if (b === undefined) { b = (global.performance && performance.now()) || Date.now(); }
      var v = Math.round(b - a);
      if (v < 0 || v > 600000) { return; }                 // 明显失真的值直接丢弃
      if (metric === 'ttfi' && v > cfg.slowTtfiMs) { state.slowSession = true; }
      push({ e: 'study_open', m: metric, v: v, slow: state.slowSession ? 1 : 0 });
    }),

    /** 补充上下文（仅白名单键生效）。 */
    ctx: safe(function (obj) { state.ctx = Object.assign({}, state.ctx, pickCtx(obj)); }),

    /** 主动上报一次自定义错误。 */
    error: safe(function (err) {
      push({ e: 'error', m: 'custom', name: scrub((err && err.name) || 'Error').slice(0, 40),
             msg: scrub((err && err.message) || '') });
    }),

    /** 远程 kill switch：置 false 后立即停止一切采集与上报。 */
    setEnabled: safe(function (on) {
      cfg.enabled = !!on;
      if (!on) {
        state.queue.length = 0;
        if (state.timer) { clearInterval(state.timer); state.timer = null; }
      }
    }),

    _internal: { routeTemplate: routeTemplate, scrub: scrub, pickCtx: pickCtx }
  };

  global.PacsRUM = API;
  if (typeof module !== 'undefined' && module.exports) { module.exports = API; }
})(typeof window !== 'undefined' ? window : globalThis);
