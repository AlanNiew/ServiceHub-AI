package com.example.ai.aftersales;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApprovalRecord {
    private Long id;
    private Long applicationId;
    private String action;
    private Long operatorId;
    private String operatorName;
    private String operatorRole;
    private String remark;
    private LocalDateTime createdAt;
}
