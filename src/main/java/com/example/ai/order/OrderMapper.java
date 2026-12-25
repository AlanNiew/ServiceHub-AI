package com.example.ai.order;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface OrderMapper {

    @Insert("INSERT INTO customer_order (order_no, user_id, status, status_reason, total_amount, discount_amount, payable_amount, refunded_amount, "
            + "payment_method, payment_status, receiver_name, receiver_phone, receiver_address, buyer_note, order_time, pay_time, ship_time, "
            + "complete_time, cancel_time, version, created_at, updated_at) "
            + "VALUES (#{orderNo}, #{userId}, #{status}, #{statusReason}, #{totalAmount}, #{discountAmount}, #{payableAmount}, #{refundedAmount}, "
            + "#{paymentMethod}, #{paymentStatus}, #{receiverName}, #{receiverPhone}, #{receiverAddress}, #{buyerNote}, #{orderTime}, #{payTime}, #{shipTime}, "
            + "#{completeTime}, #{cancelTime}, #{version}, #{createdAt}, #{updatedAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Order order);

    @Select("SELECT * FROM customer_order WHERE id = #{id}")
    Order findById(Long id);

    @Select("SELECT * FROM customer_order WHERE order_no = #{orderNo}")
    Order findByOrderNo(String orderNo);

    @Select("SELECT * FROM customer_order WHERE order_no = #{orderNo} AND user_id = #{userId}")
    Order findByOrderNoAndUserId(@Param("orderNo") String orderNo, @Param("userId") Long userId);

    @Select("<script>"
            + "SELECT * FROM customer_order "
            + "<where>"
            + "<if test='userId != null'> AND user_id = #{userId} </if>"
            + "<if test='status != null and status != \"\"'> AND status = #{status} </if>"
            + "</where>"
            + " ORDER BY id DESC LIMIT #{limit} OFFSET #{offset}"
            + "</script>")
    List<Order> selectPage(@Param("userId") Long userId, @Param("status") String status,
                           @Param("offset") int offset, @Param("limit") int limit);

    @Select("<script>"
            + "SELECT COUNT(*) FROM customer_order "
            + "<where>"
            + "<if test='userId != null'> AND user_id = #{userId} </if>"
            + "<if test='status != null and status != \"\"'> AND status = #{status} </if>"
            + "</where>"
            + "</script>")
    long countPage(@Param("userId") Long userId, @Param("status") String status);

    @Select("<script>"
            + "SELECT * FROM customer_order "
            + "<where>"
            + "<if test='userId != null'> AND user_id = #{userId} </if>"
            + "<if test='status != null and status != \"\"'> AND status = #{status} </if>"
            + "<if test='fromInclusive != null'> AND order_time &gt;= #{fromInclusive} </if>"
            + "<if test='toExclusive != null'> AND order_time &lt; #{toExclusive} </if>"
            + "</where>"
            + " ORDER BY id DESC LIMIT #{limit} OFFSET #{offset}"
            + "</script>")
    List<Order> selectPageByFilter(@Param("userId") Long userId, @Param("status") String status,
                                   @Param("fromInclusive") LocalDateTime fromInclusive,
                                   @Param("toExclusive") LocalDateTime toExclusive,
                                   @Param("offset") int offset, @Param("limit") int limit);

    @Select("<script>"
            + "SELECT COUNT(*) FROM customer_order "
            + "<where>"
            + "<if test='userId != null'> AND user_id = #{userId} </if>"
            + "<if test='status != null and status != \"\"'> AND status = #{status} </if>"
            + "<if test='fromInclusive != null'> AND order_time &gt;= #{fromInclusive} </if>"
            + "<if test='toExclusive != null'> AND order_time &lt; #{toExclusive} </if>"
            + "</where>"
            + "</script>")
    long countPageByFilter(@Param("userId") Long userId, @Param("status") String status,
                           @Param("fromInclusive") LocalDateTime fromInclusive,
                           @Param("toExclusive") LocalDateTime toExclusive);

    @Select("SELECT * FROM customer_order WHERE user_id = #{userId} ORDER BY id DESC LIMIT #{limit}")
    List<Order> findRecentByUserId(@Param("userId") Long userId, @Param("limit") int limit);

    @Select("<script>"
            + "SELECT DISTINCT o.* FROM customer_order o LEFT JOIN order_item i ON i.order_id = o.id "
            + "WHERE o.user_id = #{userId} "
            + "<if test='status != null and status != \"\"'> AND o.status = #{status} </if>"
            + "<if test='keyword != null and keyword != \"\"'> AND (o.order_no LIKE CONCAT('%', #{keyword}, '%') OR i.product_name LIKE CONCAT('%', #{keyword}, '%')) </if>"
            + " ORDER BY o.id DESC LIMIT #{limit}"
            + "</script>")
    List<Order> searchByCustomer(@Param("userId") Long userId, @Param("status") String status,
                                 @Param("keyword") String keyword, @Param("limit") int limit);

    @Select("SELECT * FROM customer_order WHERE user_id = #{userId} AND status IN ('PAID','SHIPPED','COMPLETED') ORDER BY id DESC LIMIT 20")
    List<Order> findAfterSalesCandidates(Long userId);

    @Update("UPDATE customer_order SET status = #{status}, status_reason = #{statusReason}, payment_status = #{paymentStatus}, "
            + "pay_time = COALESCE(#{payTime}, pay_time), ship_time = COALESCE(#{shipTime}, ship_time), "
            + "complete_time = COALESCE(#{completeTime}, complete_time), cancel_time = COALESCE(#{cancelTime}, cancel_time), "
            + "version = version + 1, updated_at = #{updatedAt} "
            + "WHERE id = #{id} AND version = #{version}")
    int updateStatus(Order order);

    @Update("UPDATE customer_order SET refunded_amount = refunded_amount + #{delta}, updated_at = #{updatedAt} WHERE id = #{id}")
    int addRefundedAmount(@Param("id") Long id, @Param("delta") BigDecimal delta, @Param("updatedAt") LocalDateTime updatedAt);

    @Select("SELECT COUNT(*) FROM customer_order WHERE status = #{status}")
    long countByStatus(String status);
}
