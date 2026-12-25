package com.example.ai.tool;

import com.example.ai.common.util.JsonUtils;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Single source of truth for tool names, JSON schemas, permission floors and descriptions.
 * Agent callbacks, validators, logs and (later) MCP/ops tooling all read from here.
 */
@Component
public class ToolRegistry {

    private final Map<String, ToolSpec> specs;

    public ToolRegistry() {
        Map<String, ToolSpec> map = new LinkedHashMap<>();
        register(map, new ToolSpec(ToolNames.QUERY_ORDER,
                "查询当前登录用户自己的订单。传 orderNo 返回订单详情（商品、金额、状态、收货信息）；不传则返回最近订单列表。",
                "ORDER", ToolSpec.ROLE_CUSTOMER, false, JsonUtils.toMap("""
                        {"type":"object","properties":{
                          "orderNo":{"type":"string","description":"订单号，例如 SO202612010001；不传时返回最近订单","pattern":"^SO[0-9]{8,20}$"},
                          "limit":{"type":"integer","minimum":1,"maximum":10,"description":"不传订单号时返回的订单数量，默认 5"}
                        },"additionalProperties":false}
                        """)));
        register(map, new ToolSpec(ToolNames.QUERY_LOGISTICS,
                "按订单号（SO 开头）或物流运单号（SF 开头）查询当前登录用户订单的物流轨迹。",
                "LOGISTICS", ToolSpec.ROLE_CUSTOMER, false, JsonUtils.toMap("""
                        {"type":"object","properties":{
                          "orderNoOrTracking":{"type":"string","description":"订单号（SO 开头）或运单号（SF 开头）","pattern":"^(SO|SF)[0-9]{8,20}$"}
                        },"required":["orderNoOrTracking"],"additionalProperties":false}
                        """)));
        register(map, new ToolSpec(ToolNames.SEARCH_KNOWLEDGE,
                "检索企业知识库（退款政策、配送规则、发票、保修等），返回与问题最相关的文档片段及来源元数据。无可靠依据时返回空列表。",
                "KNOWLEDGE", ToolSpec.ROLE_CUSTOMER, false, JsonUtils.toMap("""
                        {"type":"object","properties":{
                          "query":{"type":"string","description":"用户的问题或检索关键词","maxLength":200},
                          "topK":{"type":"integer","minimum":1,"maximum":10,"description":"返回片段数量，默认 5"}
                        },"required":["query"],"additionalProperties":false}
                        """)));
        register(map, new ToolSpec(ToolNames.CHECK_REFUND_ELIGIBILITY,
                "校验当前用户某个订单是否符合售后（退款/退货退款/换货）条件，返回是否可申请、可退金额、申请截止日期与原因。不会修改任何数据。",
                "AFTERSALES", ToolSpec.ROLE_CUSTOMER, false, JsonUtils.toMap("""
                        {"type":"object","properties":{
                          "orderNo":{"type":"string","description":"订单号，例如 SO202612010001","pattern":"^SO[0-9]{8,20}$"},
                          "type":{"type":"string","enum":["REFUND_ONLY","RETURN_REFUND","EXCHANGE"],"description":"售后类型：REFUND_ONLY 仅退款，RETURN_REFUND 退货退款，EXCHANGE 换货；默认 REFUND_ONLY"}
                        },"required":["orderNo"],"additionalProperties":false}
                        """)));
        register(map, new ToolSpec(ToolNames.CREATE_REFUND_APPLICATION,
                "为当前登录用户创建一条【待人工审核】的售后申请（不会直接退款）。必须在用户明确确认后调用；后端会再次校验订单归属、售后资格与可退金额。",
                "AFTERSALES", ToolSpec.ROLE_CUSTOMER, true, JsonUtils.toMap("""
                        {"type":"object","properties":{
                          "orderNo":{"type":"string","description":"订单号，例如 SO202612010001","pattern":"^SO[0-9]{8,20}$"},
                          "type":{"type":"string","enum":["REFUND_ONLY","RETURN_REFUND","EXCHANGE"],"description":"售后类型"},
                          "reason":{"type":"string","maxLength":120,"description":"售后原因"},
                          "requestedAmount":{"type":"number","exclusiveMinimum":0,"maximum":1000000,"description":"期望退款金额，不能超过可退金额；不传则默认为全部可退金额"}
                        },"required":["orderNo","type"],"additionalProperties":false}
                        """)));
        register(map, new ToolSpec(ToolNames.QUERY_AFTER_SALES,
                "查询当前登录用户自己的售后申请进度与处理结果。可按申请编号或订单号筛选；不传则返回最近申请。",
                "AFTERSALES", ToolSpec.ROLE_CUSTOMER, false, JsonUtils.toMap("""
                        {"type":"object","properties":{
                          "applicationNo":{"type":"string","description":"售后申请编号，例如 AS202612010001","pattern":"^AS[0-9]{8,20}$"},
                          "orderNo":{"type":"string","description":"按订单号筛选","pattern":"^SO[0-9]{8,20}$"},
                          "limit":{"type":"integer","minimum":1,"maximum":10,"description":"返回数量，默认 5"}
                        },"additionalProperties":false}
                        """)));
        register(map, new ToolSpec(ToolNames.LIST_PENDING_AFTER_SALES,
                "【客服/管理员】列出待审核的售后申请。",
                "AFTERSALES_ADMIN", ToolSpec.ROLE_AGENT, false, JsonUtils.toMap("""
                        {"type":"object","properties":{
                          "limit":{"type":"integer","minimum":1,"maximum":20,"description":"返回数量，默认 10"}
                        },"additionalProperties":false}
                        """)));
        register(map, new ToolSpec(ToolNames.APPROVE_AFTER_SALES,
                "【客服/管理员】审核通过待审核的售后申请，通过后进入模拟退款流程。",
                "AFTERSALES_ADMIN", ToolSpec.ROLE_AGENT, true, JsonUtils.toMap("""
                        {"type":"object","properties":{
                          "applicationNo":{"type":"string","description":"售后申请编号","pattern":"^AS[0-9]{8,20}$"},
                          "remark":{"type":"string","maxLength":200,"description":"审核备注"}
                        },"required":["applicationNo"],"additionalProperties":false}
                        """)));
        register(map, new ToolSpec(ToolNames.REJECT_AFTER_SALES,
                "【客服/管理员】拒绝待审核的售后申请。",
                "AFTERSALES_ADMIN", ToolSpec.ROLE_AGENT, true, JsonUtils.toMap("""
                        {"type":"object","properties":{
                          "applicationNo":{"type":"string","description":"售后申请编号","pattern":"^AS[0-9]{8,20}$"},
                          "remark":{"type":"string","maxLength":200,"description":"拒绝原因"}
                        },"required":["applicationNo"],"additionalProperties":false}
                        """)));
        this.specs = Collections.unmodifiableMap(map);
    }

    private static void register(Map<String, ToolSpec> map, ToolSpec spec) {
        map.put(spec.name(), spec);
    }

    public ToolSpec get(String name) {
        return name == null ? null : specs.get(name);
    }

    public Collection<ToolSpec> all() {
        return specs.values();
    }

    public List<ToolSpec> agentTools() {
        return ToolNames.AGENT_TOOLS.stream().map(specs::get).toList();
    }

    public List<ToolSpec> staffTools() {
        return ToolNames.STAFF_TOOLS.stream().map(specs::get).toList();
    }
}
