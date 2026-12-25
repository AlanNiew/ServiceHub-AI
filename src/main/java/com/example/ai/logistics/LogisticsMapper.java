package com.example.ai.logistics;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface LogisticsMapper {

    @Insert("INSERT INTO logistics_order (order_id, order_no, carrier, tracking_no, status, shipped_at, delivered_at, last_sync_at, created_at, updated_at) "
            + "VALUES (#{orderId}, #{orderNo}, #{carrier}, #{trackingNo}, #{status}, #{shippedAt}, #{deliveredAt}, #{lastSyncAt}, #{createdAt}, #{updatedAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertLogistics(LogisticsOrder logistics);

    @Select("SELECT * FROM logistics_order WHERE order_id = #{orderId}")
    LogisticsOrder findByOrderId(Long orderId);

    @Select("SELECT * FROM logistics_order WHERE tracking_no = #{trackingNo}")
    LogisticsOrder findByTrackingNo(String trackingNo);

    @Update("UPDATE logistics_order SET status = #{status}, delivered_at = COALESCE(#{deliveredAt}, delivered_at), last_sync_at = #{lastSyncAt}, updated_at = #{updatedAt} WHERE id = #{id}")
    int updateStatus(LogisticsOrder logistics);

    @Insert("INSERT INTO logistics_track (logistics_id, tracking_no, track_time, location, description, created_at) "
            + "VALUES (#{logisticsId}, #{trackingNo}, #{trackTime}, #{location}, #{description}, #{createdAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertTrack(LogisticsTrack track);

    @Select("SELECT * FROM logistics_track WHERE logistics_id = #{logisticsId} ORDER BY track_time DESC, id DESC")
    List<LogisticsTrack> findTracks(Long logisticsId);

    @Select("SELECT COUNT(*) FROM logistics_track WHERE logistics_id = #{logisticsId}")
    long countTracks(Long logisticsId);
}
