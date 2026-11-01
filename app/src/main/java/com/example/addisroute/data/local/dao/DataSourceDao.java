package com.example.addisroute.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.example.addisroute.data.local.entity.DataSourceEntity;

import java.util.List;

@Dao
public interface DataSourceDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    void insert(DataSourceEntity source);

    @Query("SELECT * FROM data_sources ORDER BY sourceName COLLATE NOCASE")
    List<DataSourceEntity> getAll();
}
