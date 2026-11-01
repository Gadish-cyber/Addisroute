package com.example.addisroute.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.example.addisroute.data.local.entity.RecentSearchEntity;

import java.util.List;

@Dao
public interface RecentSearchDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    void insert(RecentSearchEntity search);

    @Query("SELECT * FROM recent_searches ORDER BY searchedAt DESC LIMIT :limit")
    List<RecentSearchEntity> getLatest(int limit);

    @Query("DELETE FROM recent_searches WHERE searchId NOT IN "
            + "(SELECT searchId FROM recent_searches ORDER BY searchedAt DESC LIMIT :limit)")
    void pruneToLimit(int limit);

    @Query("DELETE FROM recent_searches WHERE searchId = :searchId")
    void deleteById(String searchId);

    @Query("DELETE FROM recent_searches")
    void clear();
}
