/*
 * 企业微信群机器人告警通知（Zabbix Webhook 媒介类型脚本）
 *
 * 媒介类型参数（Parameters）
 *   webhook_url   企业微信群机器人地址（存于 Vault 宏 {$WECOM.WEBHOOK}）
 *   message       告警正文（由动作的消息模板渲染）
 *   subject       告警标题
 *   severity      事件级别名称
 *   event_id      事件 ID
 *   tenant        租户标签
 *   mention       需 @ 的成员手机号，逗号分隔（P1/P2 才传）
 *   dashboard_url 大屏跳转链接
 *
 * 合规：消息内容由固定模板渲染，禁止透传文本型监控项原始值（可能含 PHI）。
 */

var Wecom = {
    params: null,

    // 严重级别 → 颜色标记（企业微信 markdown 支持有限的颜色）
    colorOf: function (severity) {
        switch (String(severity)) {
            case 'Disaster': return 'warning';
            case 'High':     return 'warning';
            case 'Average':  return 'comment';
            default:         return 'info';
        }
    },

    iconOf: function (severity) {
        switch (String(severity)) {
            case 'Disaster': return '🔴';
            case 'High':     return '🟠';
            case 'Average':  return '🟡';
            case 'Warning':  return '🔵';
            default:         return '⚪';
        }
    },

    buildPayload: function () {
        var p = Wecom.params;
        var lines = [];
        lines.push(Wecom.iconOf(p.severity) + ' **' + p.subject + '**');
        if (p.tenant) {
            lines.push('> 租户：' + p.tenant);
        }
        lines.push('> 级别：<font color="' + Wecom.colorOf(p.severity) + '">' + p.severity + '</font>');
        lines.push('');
        lines.push(p.message);
        if (p.dashboard_url) {
            lines.push('');
            lines.push('[查看监控大屏](' + p.dashboard_url + ')');
        }

        var payload = {
            msgtype: 'markdown',
            markdown: { content: lines.join('\n') }
        };

        // 仅 P1/P2 才 @人，避免打扰疲劳
        if (p.mention) {
            payload.markdown.content += '\n<@' + p.mention.split(',').join('><@') + '>';
        }
        return JSON.stringify(payload);
    },

    send: function () {
        var request = new HttpRequest();
        request.addHeader('Content-Type: application/json');
        request.setHttpProxy(Wecom.params.http_proxy || '');

        var body = Wecom.buildPayload();
        var response = request.post(Wecom.params.webhook_url, body);
        var status = request.getStatus();

        Zabbix.log(4, '[wecom] status=' + status + ' response=' + response);

        if (status !== 200) {
            throw 'HTTP status ' + status + ': ' + response;
        }
        var parsed = JSON.parse(response);
        if (parsed.errcode !== 0) {
            throw 'WeCom API error ' + parsed.errcode + ': ' + parsed.errmsg;
        }
        return 'OK';
    }
};

try {
    Wecom.params = JSON.parse(value);

    if (!Wecom.params.webhook_url) {
        throw 'webhook_url is required';
    }
    if (!Wecom.params.message) {
        throw 'message is empty';
    }
    return Wecom.send();
} catch (error) {
    Zabbix.log(3, '[wecom] notification failed: ' + error);
    throw 'WeCom notification failed: ' + error;
}
