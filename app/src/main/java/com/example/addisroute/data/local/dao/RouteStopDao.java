package com.example.addisroute.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Transaction;

import com.example.addisroute.data.local.entity.RouteStopEntity;

import java.util.List;

@Dao
public interface RouteStopDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    void insertAll(List<RouteStopEntity> routeStops);

    @Query("SELECT * FROM route_stops WHERE routeId = :routeId ORDER BY sequenceNumber")
    List<RouteStopEntity> getStopsForRoute(String routeId);

    @Query("SELECT * FROM route_stops WHERE stopId = :stopId ORDER BY routeId, sequenceNumber")
    List<RouteStopEntity> getRoutesAtStop(String stopId);

    @Query("DELETE FROM route_stops WHERE routeId = :routeId")
    void deleteForRoute(String routeId);
}
