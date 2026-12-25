package com.example.ai.tool;

import java.util.List;

/**
 * Canonical names of the business tools exposed to the agent.
 */
public final class ToolNames {

    public static final String QUERY_ORDER = "queryOrder";
    public static final String QUERY_LOGISTICS = "queryLogistics";
    public static final String SEARCH_KNOWLEDGE = "searchKnowledge";
    public static final String CHECK_REFUND_ELIGIBILITY = "checkRefundEligibility";
    public static final String CREATE_REFUND_APPLICATION = "createRefundApplication";
    public static final String QUERY_AFTER_SALES = "queryAfterSales";
    public static final String LIST_PENDING_AFTER_SALES = "listPendingAfterSales";
    public static final String APPROVE_AFTER_SALES = "approveAfterSales";
    public static final String REJECT_AFTER_SALES = "rejectAfterSales";

    /** Tools available to the conversational agent (read tools + one confirmation-gated write tool). */
    public static final List<String> AGENT_TOOLS = List.of(
            QUERY_ORDER, QUERY_LOGISTICS, SEARCH_KNOWLEDGE,
            CHECK_REFUND_ELIGIBILITY, CREATE_REFUND_APPLICATION, QUERY_AFTER_SALES);

    /** Staff-only tools (never exposed to the customer-facing agent; reserved for MCP/ops scenarios). */
    public static final List<String> STAFF_TOOLS = List.of(
            LIST_PENDING_AFTER_SALES, APPROVE_AFTER_SALES, REJECT_AFTER_SALES);

    private ToolNames() {
    }
}
