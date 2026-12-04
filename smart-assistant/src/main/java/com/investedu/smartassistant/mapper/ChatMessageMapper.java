package com.investedu.smartassistant.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.investedu.smartassistant.entity.ChatMessage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ChatMessageMapper extends BaseMapper<ChatMessage> {
    @Select("SELECT * FROM chat_message WHERE id = #{id} FOR UPDATE")
    ChatMessage lockForAudit(@Param("id") Long id);

    @Select("SELECT * FROM chat_message WHERE session_id = #{sessionId} ORDER BY id ASC")
    List<ChatMessage> listBySessionId(@Param("sessionId") String sessionId);

    @Select("<script>SELECT * FROM chat_message WHERE session_id = #{sessionId}"
            + "<if test='beforeId != null'> AND id &lt; #{beforeId}</if>"
            + " ORDER BY id DESC LIMIT #{limit}</script>")
    List<ChatMessage> pageBefore(@Param("sessionId") String sessionId,
                                 @Param("beforeId") Long beforeId, @Param("limit") int limit);

    @Select("SELECT id, role, content FROM chat_message WHERE session_id = #{sessionId} "
            + "AND (audit_status IS NULL OR audit_status != 2) ORDER BY id DESC LIMIT #{limit}")
    List<ChatMessage> recentForModel(@Param("sessionId") String sessionId, @Param("limit") int limit);

    @Select("SELECT m.id, m.session_id, SUBSTRING(m.content, 1, 200) AS content, m.audit_status "
            + "FROM chat_message m JOIN (SELECT MAX(id) AS id FROM chat_message "
            + "WHERE user_id = #{userId} GROUP BY session_id) latest ON m.id = latest.id")
    List<ChatMessage> lastByUserId(@Param("userId") Long userId);
}
