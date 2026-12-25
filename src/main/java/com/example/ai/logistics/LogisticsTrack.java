package com.example.ai.logistics;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LogisticsTrack {
    private Long id;
    private Long logisticsId;
    private String trackingNo;
    private LocalDateTime trackTime;
    private String location;
    private String description;
    private LocalDateTime createdAt;
}
