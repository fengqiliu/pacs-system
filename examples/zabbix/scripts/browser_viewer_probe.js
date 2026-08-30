/*
 * 云 PACS 阅片器端到端合成拨测（Zabbix 7.0 "Browser" 监控项脚本）
 *
 * 监控项配置
 *   类型: Browser   Key: pacs.synthetic.viewer   类型: Text   间隔: {$SYN.INTERVAL}  超时: 60s
 *   参数(Parameters): base_url / username / password / test_study_key
 *
 * 输出
 *   一个 JSON，由依赖项（JSONPath）拆分为登录/检索/首图等监控项。
 *
 * 合规
 *   仅使用测试租户的专用账号与合成测试影像；失败截图不包含任何真实患者数据。
 *   凭据通过 Vault 宏注入，脚本内不落任何明文。
 *
 * 注意
 *   Browser 监控项的 API 细节随版本演进，部署前请对照所用 Zabbix 版本的官方文档校验
 *   （Browser 对象方法名、性能条目采集方式）。
 */

var params = JSON.parse(value);   // Zabbix 将监控项参数以 JSON 传入
var out = {
    ts: Math.floor(Date.now() / 1000),
    login: { status: 0, duration_ms: 0 },
    search: { status: 0, duration_ms: 0, results: 0 },
    viewer: { status: 0, ttfi_ms: 0, study_load_ms: 0 },
    js_errors: 0,
    failed_requests: 0,
    screenshot: "",
    error: ""
};

var browser = null;
var t0;

function elapsed(start) {
    return Math.round(Date.now() - start);
}

try {
    browser = new Browser(Browser.chromeOptions());
    browser.setScriptTimeout(30);
    browser.setSessionTimeout(60);
    browser.setElementWaitTimeout(15);

    /* ---------- 步骤 1：登录 ---------- */
    t0 = Date.now();
    browser.navigate(params.base_url + "/login");
    browser.findElement("css selector", "input[name='username']").sendKeys(params.username);
    browser.findElement("css selector", "input[name='password']").sendKeys(params.password);
    browser.findElement("css selector", "button[type='submit']").click();
    // 工作台加载完成的断言元素
    browser.findElement("css selector", "[data-testid='worklist-table']");
    out.login.duration_ms = elapsed(t0);
    out.login.status = 1;

    /* ---------- 步骤 2：检索测试检查 ---------- */
    t0 = Date.now();
    browser.findElement("css selector", "[data-testid='search-input']").sendKeys(params.test_study_key);
    browser.findElement("css selector", "[data-testid='search-submit']").click();
    var rows = browser.findElements("css selector", "[data-testid='worklist-row']");
    out.search.duration_ms = elapsed(t0);
    out.search.results = rows.length;
    out.search.status = rows.length > 0 ? 1 : 0;

    /* ---------- 步骤 3：打开影像，测量首图与整套加载 ---------- */
    t0 = Date.now();
    rows[0].click();
    // 首图渲染完成标记：阅片器在首帧绘制后置该属性
    browser.findElement("css selector", "[data-testid='viewport-canvas'][data-first-image='true']");
    out.viewer.ttfi_ms = elapsed(t0);
    // 整套序列可用标记
    browser.findElement("css selector", "[data-testid='series-panel'][data-all-loaded='true']");
    out.viewer.study_load_ms = elapsed(t0);
    out.viewer.status = 1;

    /* ---------- 采集页面性能与错误 ---------- */
    var perf = browser.collectPerfEntries();
    if (perf && perf.performance_data && perf.performance_data.summary) {
        out.nav = perf.performance_data.summary;
    }
    var err = browser.getError();
    if (err && err.message) {
        out.js_errors = 1;
        out.error = err.message;
    }
} catch (e) {
    out.error = String(e);
    // 失败留证：截图仅含测试数据
    try {
        if (browser) { out.screenshot = browser.getScreenshot(); }
    } catch (se) {
        out.error += " | screenshot failed: " + String(se);
    }
}

return JSON.stringify(out);
