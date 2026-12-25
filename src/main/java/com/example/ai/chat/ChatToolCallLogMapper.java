package com.example.ai.chat;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface ChatToolCallLogMapper {

    @Insert("INSERT INTO chat_tool_call_log (trace_id, session_id, message_id, user_id, tool_name, args_digest, result_digest, "
            + "success, duration_ms, error_message, created_at) VALUES (#{traceId}, #{sessionId}, #{messageId}, #{userId}, "
            + "#{toolName}, #{argsDigest}, #{resultDigest}, #{success}, #{durationMs}, #{errorMessage}, #{createdAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(ChatToolCallLog log);

    @Update("UPDATE chat_tool_call_log SET message_id = #{messageId} WHERE id = #{id}")
    int updateMessageId(@Param("id") Long id, @Param("messageId") Long messageId);

    @Select("SELECT * FROM chat_tool_call_log WHERE session_id = #{sessionId} ORDER BY id ASC")
    List<ChatToolCallLog> findBySessionId(Long sessionId);

    @Select("SELECT * FROM chat_tool_call_log ORDER BY id DESC LIMIT #{limit}")
    List<ChatToolCallLog> findRecent(int limit);

    @Select("SELECT COUNT(*) FROM chat_tool_call_log")
    long countAll();
}
