package com.example.ai.chat;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ChatMessageMapper {

    @Insert("INSERT INTO chat_message (session_id, user_id, role, content, intent, trace_id, prompt_version, prompt_tokens, "
            + "completion_tokens, citations_json, tool_calls_json, degraded, created_at) VALUES (#{sessionId}, #{userId}, #{role}, "
            + "#{content}, #{intent}, #{traceId}, #{promptVersion}, #{promptTokens}, #{completionTokens}, #{citationsJson}, "
            + "#{toolCallsJson}, #{degraded}, #{createdAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(ChatMessage message);

    @org.apache.ibatis.annotations.Update("UPDATE chat_message SET intent = #{intent}, trace_id = #{traceId} WHERE id = #{id}")
    int updateMeta(@Param("id") Long id, @Param("intent") String intent, @Param("traceId") String traceId);

    @Select("SELECT * FROM chat_message WHERE session_id = #{sessionId} ORDER BY id ASC")
    List<ChatMessage> findBySessionId(Long sessionId);

    @Select("SELECT * FROM chat_message WHERE session_id = #{sessionId} ORDER BY id ASC LIMIT #{limit} OFFSET #{offset}")
    List<ChatMessage> selectPage(@Param("sessionId") Long sessionId, @Param("offset") int offset, @Param("limit") int limit);

    @Select("SELECT COUNT(*) FROM chat_message WHERE session_id = #{sessionId}")
    long countBySessionId(Long sessionId);

    @Select("SELECT * FROM (SELECT * FROM chat_message WHERE session_id = #{sessionId} ORDER BY id DESC LIMIT #{limit}) t ORDER BY t.id ASC")
    List<ChatMessage> findRecent(@Param("sessionId") Long sessionId, @Param("limit") int limit);

    @Select("SELECT COUNT(*) FROM chat_message")
    long countAll();

    @Delete("DELETE FROM chat_message WHERE session_id = #{sessionId}")
    int deleteBySessionId(Long sessionId);
}
