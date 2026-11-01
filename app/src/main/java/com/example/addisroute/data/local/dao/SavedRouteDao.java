package com.example.addisroute.data.local.dao;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import com.example.addisroute.data.local.entity.SavedRouteEntity;

import java.util.List;

@Dao
public interface SavedRouteDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    void insert(SavedRouteEntity route);

    @Update
    int update(SavedRouteEntity route);

    @Delete
    int delete(SavedRouteEntity route);

    @Query("SELECT * FROM saved_routes ORDER BY updatedAt DESC")
    List<SavedRouteEntity> getAll();
}
