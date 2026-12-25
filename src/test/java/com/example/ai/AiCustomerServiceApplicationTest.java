package com.example.ai;

import com.example.ai.order.Order;
import com.example.ai.order.OrderMapper;
import com.example.ai.order.OrderItemMapper;
import com.example.ai.order.ProductMapper;
import com.example.ai.aftersales.AftersalesApplicationMapper;
import com.example.ai.aftersales.ApprovalRecordMapper;
import com.example.ai.aftersales.RefundRecordMapper;
import com.example.ai.knowledge.KnowledgeService;
import com.example.ai.knowledge.dto.CreateKnowledgeBaseRequest;
import com.example.ai.auth.UserAccount;
import com.example.ai.auth.UserMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Map;
import java.util.UUID;
import java.util.List;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AiCustomerServiceApplicationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private OrderMapper orderMapper;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private ProductMapper productMapper;

    @Autowired
    private OrderItemMapper orderItemMapper;

    @Autowired
    private KnowledgeService knowledgeService;

    @Autowired
    private AftersalesApplicationMapper aftersalesApplicationMapper;

    @Autowired
    private ApprovalRecordMapper approvalRecordMapper;

    @Autowired
    private RefundRecordMapper refundRecordMapper;

    @Test
    void applicationContextStartsWithTestProfile() {
        // Context startup verifies Spring wiring, H2 configuration, and Flyway migrations.
    }

    @Test
    void protectedOrderEndpointRejectsAnonymousRequests() throws Exception {
        mockMvc.perform(get("/api/orders"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void publicHealthCheckDoesNotExposeDependencyDetails() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    void customerCanRegisterLoginAndReadOwnProfile() throws Exception {
        String username = "test_" + UUID.randomUUID().toString().substring(0, 8);
        String password = "test-password-123";
        mockMvc.perform(post("/api/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "username", username,
                                "password", password,
                                "displayName", "Integration Test"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username", is(username)));

        String loginBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "username", username,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode loginJson = objectMapper.readTree(loginBody);
        String token = loginJson.path("data").path("token").asText();

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username", is(username)));

        List<Order> demoOrders = orderMapper.selectPage(null, null, 0, 100);
        assertTrue(demoOrders.size() >= 20, "demo profile should seed at least 20 orders");
        Long customerId = loginJson.path("data").path("user").path("id").asLong();
        Order anotherCustomerOrder = demoOrders.stream()
                .filter(order -> !order.getUserId().equals(customerId))
                .findFirst().orElseThrow();
        mockMvc.perform(get("/api/orders/" + anotherCustomerOrder.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
    }

    @Test
    void chatPersistsUserAndAssistantMessagesWithRequestTraceId() throws Exception {
        String token = login("demo_customer", "Demo123456");
        String traceId = "chat-smoke-" + UUID.randomUUID().toString().substring(0, 8);

        mockMvc.perform(post("/api/chat")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Trace-Id", traceId)
                        .contentType(APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("message", "你好"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.traceId", is(traceId)))
                .andExpect(jsonPath("$.data.userMessageId").isNumber())
                .andExpect(jsonPath("$.data.assistantMessageId").isNumber())
                .andExpect(jsonPath("$.data.answer").isNotEmpty());
    }

    @Test
    void streamingChatFinishesWithTheRequestTraceId() throws Exception {
        String token = login("demo_customer", "Demo123456");
        String traceId = "sse-smoke-" + UUID.randomUUID().toString().substring(0, 8);

        MvcResult pending = mockMvc.perform(post("/api/chat/stream")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Trace-Id", traceId)
                        .contentType(APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("message", "你好"))))
                .andExpect(request().asyncStarted())
                .andReturn();

        mockMvc.perform(asyncDispatch(pending))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(traceId)));
    }

    @Test
    void partialRefundIsIdempotentAndRequiresStaffApproval() throws Exception {
        UserAccount demoCustomer = userMapper.findByUsername("demo_customer");
        UserAccount demoAgent = userMapper.findByUsername("demo_agent");
        assertTrue(demoCustomer != null && demoAgent != null, "local demo accounts should be seeded");
        String customerToken = login("demo_customer", "Demo123456");
        String agentToken = login("demo_agent", "Demo123456");

        Order order = orderMapper.selectPage(demoCustomer.getId(), "COMPLETED", 0, 20).stream()
                .filter(candidate -> candidate.getCompleteTime() != null
                        && candidate.getCompleteTime().isAfter(LocalDateTime.now().minusDays(7)))
                .findFirst().orElseThrow(() -> new AssertionError("expected an eligible completed demo order"));
        mockMvc.perform(get("/api/aftersales/eligibility")
                        .param("orderNo", order.getOrderNo())
                        .param("type", "REFUND_ONLY")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.eligible", is(true)));

        String idempotencyKey = "after-sales-test-" + UUID.randomUUID();
        byte[] requestBody = objectMapper.writeValueAsBytes(Map.of(
                "orderNo", order.getOrderNo(),
                "type", "REFUND_ONLY",
                "reason", "Integration test partial refund",
                "requestedAmount", new BigDecimal("5.00")));
        String submitBody = mockMvc.perform(post("/api/aftersales")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode submitted = objectMapper.readTree(submitBody).path("data");
        long applicationId = submitted.path("id").asLong();

        mockMvc.perform(post("/api/aftersales")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id", is((int) applicationId)));
        mockMvc.perform(get("/api/approvals/pending")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/approvals/" + applicationId + "/approve")
                        .header("Authorization", "Bearer " + agentToken)
                        .contentType(APPLICATION_JSON)
                        .content("{\"remark\":\"Approve integration test\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status", is("REFUNDED")));
        mockMvc.perform(post("/api/approvals/" + applicationId + "/approve")
                        .header("Authorization", "Bearer " + agentToken)
                        .contentType(APPLICATION_JSON)
                        .content("{\"remark\":\"Duplicate approval must not execute again\"}"))
                .andExpect(status().isConflict());
        assertEquals("SUCCESS", refundRecordMapper.findByApplicationId(applicationId).getStatus());
        assertEquals(1, approvalRecordMapper.findByApplicationId(applicationId).stream()
                .filter(record -> "APPROVE".equals(record.getAction())).count());
        Order updatedOrder = orderMapper.findById(order.getId());
        assertTrue("COMPLETED".equals(updatedOrder.getStatus()), "partial refund must retain completed order status");
        assertTrue(new BigDecimal("5.00").compareTo(updatedOrder.getRefundedAmount()) == 0);
    }

    @Test
    void concurrentDuplicateAfterSalesSubmissionsReturnOneApplication() throws Exception {
        UserAccount customer = userMapper.findByUsername("demo_customer");
        String customerToken = login("demo_customer", "Demo123456");
        String agentToken = login("demo_agent", "Demo123456");
        Order order = orderMapper.selectPage(customer.getId(), "COMPLETED", 0, 20).stream()
                .filter(candidate -> candidate.getCompleteTime() != null
                        && candidate.getCompleteTime().isAfter(LocalDateTime.now().minusDays(7)))
                .filter(candidate -> aftersalesApplicationMapper.findActiveByOrderId(candidate.getId()) == null)
                .findFirst().orElseThrow(() -> new AssertionError("expected an eligible order without active after-sales"));
        String idempotencyKey = "concurrent-after-sales-" + UUID.randomUUID();
        byte[] requestBody = objectMapper.writeValueAsBytes(Map.of(
                "orderNo", order.getOrderNo(),
                "type", "REFUND_ONLY",
                "reason", "Concurrent idempotency test",
                "requestedAmount", new BigDecimal("5.00")));
        int callersCount = 8;
        ExecutorService callers = Executors.newFixedThreadPool(callersCount);
        CountDownLatch ready = new CountDownLatch(callersCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> responses = new ArrayList<>();
        long applicationId = -1L;

        try {
            for (int i = 0; i < callersCount; i++) {
                responses.add(callers.submit(() -> {
                    ready.countDown();
                    start.await();
                    return mockMvc.perform(post("/api/aftersales")
                                    .header("Authorization", "Bearer " + customerToken)
                                    .header("Idempotency-Key", idempotencyKey)
                                    .contentType(APPLICATION_JSON)
                                    .content(requestBody))
                            .andReturn();
                }));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS), "all concurrent callers should be ready");
            start.countDown();
            for (Future<MvcResult> response : responses) {
                MvcResult result = response.get(10, TimeUnit.SECONDS);
                assertEquals(200, result.getResponse().getStatus());
                long returnedId = objectMapper.readTree(result.getResponse().getContentAsString())
                        .path("data").path("id").asLong();
                if (applicationId < 0) {
                    applicationId = returnedId;
                } else {
                    assertEquals(applicationId, returnedId);
                }
            }
        } finally {
            start.countDown();
            callers.shutdownNow();
        }

        assertEquals(applicationId,
                aftersalesApplicationMapper.findByUserAndIdempotency(customer.getId(), idempotencyKey).getId());
        assertEquals(1, approvalRecordMapper.countByApplicationId(applicationId));
        mockMvc.perform(post("/api/approvals/" + applicationId + "/reject")
                        .header("Authorization", "Bearer " + agentToken)
                        .contentType(APPLICATION_JSON)
                        .content("{\"remark\":\"Clean up concurrent idempotency test\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void orderListFiltersByInclusiveDateRangeAndRejectsReversedRange() throws Exception {
        UserAccount customer = userMapper.findByUsername("demo_customer");
        Order order = orderMapper.selectPage(customer.getId(), null, 0, 20).get(0);
        assertTrue(productMapper.countEnabled() >= 20, "demo catalog should contain at least 20 products");
        assertTrue(productMapper.findById(orderItemMapper.findByOrderId(order.getId()).get(0).getProductId()) != null,
                "demo order items should refer to catalog products");
        String date = order.getOrderTime().toLocalDate().toString();
        String token = login("demo_customer", "Demo123456");

        mockMvc.perform(get("/api/orders")
                        .param("status", order.getStatus())
                        .param("fromDate", date)
                        .param("toDate", date)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total", is(1)));
        mockMvc.perform(get("/api/orders")
                        .param("fromDate", "2026-12-26")
                        .param("toDate", "2026-12-25")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
    }

    @Test
    void knowledgeSearchIsScopedToTheSelectedKnowledgeBase() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        var targetBase = knowledgeService.createBase(new CreateKnowledgeBaseRequest("Scoped KB " + suffix,
                "Integration test base"));
        var otherBase = knowledgeService.createBase(new CreateKnowledgeBaseRequest("Other KB " + suffix,
                "Isolation target"));
        String title = "Unique telescope policy " + suffix;
        String body = "The zorvax telescope warranty requires a violet calibration seal before the observatory accepts a repair.";
        MockMultipartFile file = new MockMultipartFile("file", "telescope-policy.md", "text/markdown",
                body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var uploaded = knowledgeService.upload(file, title, "v1", null, null, "test", targetBase.id(), null);

        var selectedResults = knowledgeService.search("zorvax telescope violet calibration seal", 5, targetBase.id());
        var isolatedResults = knowledgeService.search("zorvax telescope violet calibration seal", 5, otherBase.id());

        assertTrue(selectedResults.hits().stream().anyMatch(hit -> uploaded.title().equals(hit.title())));
        assertTrue(isolatedResults.hits().isEmpty(), "knowledge search must not leak chunks across bases");
    }

    @Test
    void disabledAndDeletedKnowledgeDocumentsDisappearFromCachedSearchResults() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        var base = knowledgeService.createBase(new CreateKnowledgeBaseRequest("Lifecycle KB " + suffix,
                "Document lifecycle integration test"));
        String title = "Zorvax calibration policy " + suffix;
        String body = "The zorvax telescope requires a violet calibration seal before the observatory accepts repair.";
        MockMultipartFile file = new MockMultipartFile("file", "zorvax-policy.md", "text/markdown",
                body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var document = knowledgeService.upload(file, title, "v1", null, null, "test", base.id(), null);
        String query = "zorvax telescope violet calibration seal";

        assertTrue(knowledgeService.search(query, 5, base.id()).hits().stream()
                .anyMatch(hit -> title.equals(hit.title())));
        knowledgeService.updateEnabled(document.id(), false);
        assertTrue(knowledgeService.search(query, 5, base.id()).hits().stream()
                .noneMatch(hit -> title.equals(hit.title())), "disabled document must not survive in the search cache");

        knowledgeService.updateEnabled(document.id(), true);
        assertTrue(knowledgeService.search(query, 5, base.id()).hits().stream()
                .anyMatch(hit -> title.equals(hit.title())), "enabling a document should repopulate its vectors");
        knowledgeService.delete(document.id());
        assertTrue(knowledgeService.search(query, 5, base.id()).hits().stream()
                .noneMatch(hit -> title.equals(hit.title())), "deleted document must not survive in the search cache");
    }

    @Test
    void knowledgeBaseCreationRequiresAdminRole() throws Exception {
        String customerToken = login("demo_customer", "Demo123456");
        mockMvc.perform(post("/api/knowledge/bases")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("name", "Unauthorized KB"))))
                .andExpect(status().isForbidden());

        String adminToken = login("demo_admin", "Demo123456");
        mockMvc.perform(post("/api/knowledge/bases")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("name", "Admin KB " + UUID.randomUUID()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled", is(true)));
    }

    @Test
    void refundRetryRequiresAdminRole() throws Exception {
        String agentToken = login("demo_agent", "Demo123456");
        mockMvc.perform(post("/api/approvals/999999/retry-refund")
                        .header("Authorization", "Bearer " + agentToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void differentOrdersCanHaveIndependentActiveAfterSalesApplications() throws Exception {
        UserAccount customer = userMapper.findByUsername("demo_customer");
        String token = login("demo_customer", "Demo123456");
        List<Order> eligible = orderMapper.selectPage(customer.getId(), "SHIPPED", 0, 20).stream()
                .filter(order -> order.getShipTime() != null
                        && order.getShipTime().isAfter(LocalDateTime.now().minusDays(15)))
                .filter(order -> aftersalesApplicationMapper.findActiveByOrderId(order.getId()) == null)
                .limit(2).toList();
        assertTrue(eligible.size() == 2, "expected two eligible shipped demo orders without active requests");

        for (Order order : eligible) {
            mockMvc.perform(post("/api/aftersales")
                            .header("Authorization", "Bearer " + token)
                            .header("Idempotency-Key", "multi-order-" + order.getId() + "-" + UUID.randomUUID())
                            .contentType(APPLICATION_JSON)
                            .content(objectMapper.writeValueAsBytes(Map.of(
                                    "orderNo", order.getOrderNo(),
                                    "type", "EXCHANGE",
                                    "reason", "Integration test exchange"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status", is("PENDING")));
        }

        assertTrue(eligible.stream().allMatch(order ->
                aftersalesApplicationMapper.findActiveByOrderId(order.getId()) != null));
    }

    private String login(String username, String password) throws Exception {
        String response = mockMvc.perform(post("/api/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("token").asText();
    }
}
