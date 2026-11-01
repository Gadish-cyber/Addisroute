package com.example.addisroute.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.example.addisroute.data.local.entity.StopEntity;

import java.util.List;

@Dao
public interface StopDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    void insertAll(List<StopEntity> stops);

    @Query("SELECT * FROM stops WHERE stopId = :stopId LIMIT 1")
    StopEntity findById(String stopId);

    @Query("SELECT * FROM stops "
            + "WHERE name LIKE '%' || :query || '%' COLLATE NOCASE "
            + "OR nameEn LIKE '%' || :query || '%' COLLATE NOCASE "
            + "OR nameAm LIKE '%' || :query || '%' COLLATE NOCASE "
            + "OR areaName LIKE '%' || :query || '%' COLLATE NOCASE "
            + "ORDER BY name COLLATE NOCASE LIMIT :limit")
    List<StopEntity> search(String query, int limit);

    @Query("SELECT * FROM stops ORDER BY name COLLATE NOCASE")
    List<StopEntity> getAll();
}
