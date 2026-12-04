package com.investedu.smartassistant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 保留每次人工审核对应的内容快照，编辑或删除原记录后仍可追溯。 */
@Data
@TableName("content_audit_log")
public class ContentAuditLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String contentType;
    private Long contentId;
    private Long ownerId;
    private String action;
    private String reason;
    private Integer previousStatus;
    private Integer auditStatus;
    private Long auditBy;
    private LocalDateTime auditAt;
    private String contentVersion;
    private String contentSnapshot;
}
