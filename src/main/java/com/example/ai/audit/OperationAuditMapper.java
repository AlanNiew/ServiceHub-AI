package com.example.ai.audit;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OperationAuditMapper {

    @Insert("INSERT INTO operation_audit_log (trace_id, user_id, username, role, action, resource_type, resource_id, detail, result, ip, created_at) "
            + "VALUES (#{traceId}, #{userId}, #{username}, #{role}, #{action}, #{resourceType}, #{resourceId}, #{detail}, #{result}, #{ip}, #{createdAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(OperationAudit audit);

    @Select("<script>"
            + "SELECT * FROM operation_audit_log "
            + "<where>"
            + "<if test='action != null and action != \"\"'> AND action = #{action} </if>"
            + "<if test='userId != null'> AND user_id = #{userId} </if>"
            + "</where>"
            + " ORDER BY id DESC LIMIT #{limit} OFFSET #{offset}"
            + "</script>")
    List<OperationAudit> selectPage(@Param("action") String action, @Param("userId") Long userId,
                                    @Param("offset") int offset, @Param("limit") int limit);

    @Select("<script>"
            + "SELECT COUNT(*) FROM operation_audit_log "
            + "<where>"
            + "<if test='action != null and action != \"\"'> AND action = #{action} </if>"
            + "<if test='userId != null'> AND user_id = #{userId} </if>"
            + "</where>"
            + "</script>")
    long countPage(@Param("action") String action, @Param("userId") Long userId);
}
