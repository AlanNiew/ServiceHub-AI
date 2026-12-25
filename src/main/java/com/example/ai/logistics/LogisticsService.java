package com.example.ai.logistics;

import com.example.ai.common.exception.BizException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Read model for logistics tracking plus a local track-append helper used by demos/tests.
 */
@Service
public class LogisticsService {

    private final LogisticsMapper logisticsMapper;

    public LogisticsService(LogisticsMapper logisticsMapper) {
        this.logisticsMapper = logisticsMapper;
    }

    /**
     * @return tracking map, or {@code null} when the order has not shipped yet.
     */
    public Map<String, Object> trackingByOrderId(Long orderId) {
        LogisticsOrder logistics = logisticsMapper.findByOrderId(orderId);
        if (logistics == null) {
            return null;
        }
        List<LogisticsTrack> tracks = logisticsMapper.findTracks(logistics.getId());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("carrier", logistics.getCarrier());
        result.put("trackingNo", logistics.getTrackingNo());
        result.put("logisticsStatus", logistics.getStatus());
        result.put("logisticsStatusLabel", LogisticsStatus.labelOf(logistics.getStatus()));
        result.put("shippedAt", logistics.getShippedAt());
        result.put("deliveredAt", logistics.getDeliveredAt());
        result.put("lastSyncAt", logistics.getLastSyncAt());
        result.put("tracks", tracks.stream().map(t -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("trackTime", t.getTrackTime());
            m.put("location", t.getLocation());
            m.put("description", t.getDescription());
            return m;
        }).toList());
        return result;
    }

    public LogisticsOrder trackingByTrackingNo(String trackingNo) {
        return logisticsMapper.findByTrackingNo(trackingNo);
    }

    public Map<String, Object> requireTrackingByOrderId(Long orderId) {
        Map<String, Object> tracking = trackingByOrderId(orderId);
        if (tracking == null) {
            throw BizException.notFound("该订单尚未发货，暂无物流信息");
        }
        return tracking;
    }

    public void appendTrack(Long orderId, String status, LocalDateTime trackTime, String location, String description) {
        LogisticsOrder logistics = logisticsMapper.findByOrderId(orderId);
        if (logistics == null) {
            throw BizException.notFound("物流单不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        logisticsMapper.insertTrack(LogisticsTrack.builder()
                .logisticsId(logistics.getId())
                .trackingNo(logistics.getTrackingNo())
                .trackTime(trackTime)
                .location(location)
                .description(description)
                .createdAt(now)
                .build());
        logistics.setStatus(status);
        if (LogisticsStatus.SIGNED.name().equals(status)) {
            logistics.setDeliveredAt(trackTime);
        }
        logistics.setLastSyncAt(now);
        logistics.setUpdatedAt(now);
        logisticsMapper.updateStatus(logistics);
    }
}
