package com.example.ai.aftersales;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface RefundRecordMapper {

    @Insert("INSERT INTO refund_record (application_id, order_no, user_id, refund_no, amount, status, fail_reason, retry_count, gateway_txn_no, executed_at, created_at, updated_at) "
            + "VALUES (#{applicationId}, #{orderNo}, #{userId}, #{refundNo}, #{amount}, #{status}, #{failReason}, #{retryCount}, #{gatewayTxnNo}, #{executedAt}, #{createdAt}, #{updatedAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(RefundRecord record);

    @Select("SELECT * FROM refund_record WHERE application_id = #{applicationId}")
    RefundRecord findByApplicationId(Long applicationId);

    @Update("UPDATE refund_record SET status = #{status}, fail_reason = #{failReason}, retry_count = #{retryCount}, "
            + "gateway_txn_no = #{gatewayTxnNo}, executed_at = #{executedAt}, updated_at = #{updatedAt} "
            + "WHERE id = #{id}")
    int updateResult(@Param("id") Long id, @Param("status") String status, @Param("failReason") String failReason,
                     @Param("retryCount") int retryCount, @Param("gatewayTxnNo") String gatewayTxnNo,
                     @Param("executedAt") LocalDateTime executedAt, @Param("updatedAt") LocalDateTime updatedAt);

    @Update("UPDATE refund_record SET status = #{newStatus}, updated_at = #{updatedAt} "
            + "WHERE id = #{id} AND status = #{expectedStatus}")
    int transitionStatus(@Param("id") Long id, @Param("expectedStatus") String expectedStatus,
                         @Param("newStatus") String newStatus, @Param("updatedAt") LocalDateTime updatedAt);

    @Select("SELECT COUNT(*) FROM refund_record WHERE status = #{status}")
    long countByStatus(String status);
}
