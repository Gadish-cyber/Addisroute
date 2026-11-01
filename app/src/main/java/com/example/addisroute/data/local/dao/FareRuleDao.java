package com.example.addisroute.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.example.addisroute.data.local.entity.FareRuleEntity;

import java.util.List;

@Dao
public interface FareRuleDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    void insertAll(List<FareRuleEntity> rules);

    @Query("SELECT * FROM fare_rules "
            + "WHERE transportMode = :transportMode "
            + "AND isVerified = 1 "
            + "AND effectiveFrom <= :atTime "
            + "AND (effectiveUntil IS NULL OR effectiveUntil > :atTime) "
            + "AND (routeId IS NULL OR routeId = :routeId)")
    List<FareRuleEntity> findApplicable(String transportMode, String routeId, long atTime);
}
