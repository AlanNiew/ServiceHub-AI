package com.example.ai.aftersales;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface AftersalesApplicationMapper {

    @Insert("INSERT INTO aftersales_application (application_no, order_id, order_no, user_id, type, reason, description, status, "
            + "requested_amount, eligible_amount, approved_amount, idempotency_key, active_key, status_reason, approver_id, approved_at, created_at, updated_at) "
            + "VALUES (#{applicationNo}, #{orderId}, #{orderNo}, #{userId}, #{type}, #{reason}, #{description}, #{status}, "
            + "#{requestedAmount}, #{eligibleAmount}, #{approvedAmount}, #{idempotencyKey}, #{activeKey}, #{statusReason}, #{approverId}, #{approvedAt}, #{createdAt}, #{updatedAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AftersalesApplication application);

    @Select("SELECT * FROM aftersales_application WHERE id = #{id}")
    AftersalesApplication findById(Long id);

    @Select("SELECT * FROM aftersales_application WHERE application_no = #{applicationNo}")
    AftersalesApplication findByApplicationNo(String applicationNo);

    @Select("SELECT * FROM aftersales_application WHERE user_id = #{userId} AND idempotency_key = #{idempotencyKey}")
    AftersalesApplication findByUserAndIdempotency(@Param("userId") Long userId, @Param("idempotencyKey") String idempotencyKey);

    @Select("SELECT * FROM aftersales_application WHERE order_id = #{orderId} AND active_key IS NOT NULL LIMIT 1")
    AftersalesApplication findActiveByOrderId(Long orderId);

    @Select("SELECT * FROM aftersales_application WHERE order_id = #{orderId} ORDER BY id DESC")
    List<AftersalesApplication> findByOrderId(Long orderId);

    @Select("<script>"
            + "SELECT * FROM aftersales_application "
            + "<where>"
            + "<if test='userId != null'> AND user_id = #{userId} </if>"
            + "<if test='status != null and status != \"\"'> AND status = #{status} </if>"
            + "</where>"
            + " ORDER BY id DESC LIMIT #{limit} OFFSET #{offset}"
            + "</script>")
    List<AftersalesApplication> selectPage(@Param("userId") Long userId, @Param("status") String status,
                                           @Param("offset") int offset, @Param("limit") int limit);

    @Select("<script>"
            + "SELECT COUNT(*) FROM aftersales_application "
            + "<where>"
            + "<if test='userId != null'> AND user_id = #{userId} </if>"
            + "<if test='status != null and status != \"\"'> AND status = #{status} </if>"
            + "</where>"
            + "</script>")
    long countPage(@Param("userId") Long userId, @Param("status") String status);

    @Update("UPDATE aftersales_application SET status = #{newStatus}, status_reason = #{statusReason}, "
            + "approved_amount = #{approvedAmount}, approver_id = #{approverId}, approved_at = #{approvedAt}, "
            + "active_key = #{activeKey}, updated_at = #{updatedAt} "
            + "WHERE id = #{id} AND status = #{expectedStatus}")
    int updateStatus(@Param("id") Long id, @Param("expectedStatus") String expectedStatus,
                     @Param("newStatus") String newStatus, @Param("statusReason") String statusReason,
                     @Param("approvedAmount") java.math.BigDecimal approvedAmount,
                     @Param("approverId") Long approverId, @Param("approvedAt") LocalDateTime approvedAt,
                     @Param("activeKey") String activeKey, @Param("updatedAt") LocalDateTime updatedAt);

    @Select("SELECT COUNT(*) FROM aftersales_application WHERE status = #{status}")
    long countByStatus(String status);
}
