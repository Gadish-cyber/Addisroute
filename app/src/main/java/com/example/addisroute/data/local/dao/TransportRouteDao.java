package com.example.addisroute.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.example.addisroute.data.local.entity.TransportRouteEntity;

import java.util.List;

@Dao
public interface TransportRouteDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    void insertAll(List<TransportRouteEntity> routes);

    @Query("SELECT * FROM transport_routes WHERE routeId = :routeId LIMIT 1")
    TransportRouteEntity findById(String routeId);

    @Query("SELECT * FROM transport_routes ORDER BY routeName COLLATE NOCASE")
    List<TransportRouteEntity> getAll();
}
