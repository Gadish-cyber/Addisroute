package com.example.addisroute.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "data_sources")
public class DataSourceEntity {
    @PrimaryKey
    @NonNull
    public String sourceId = "";

    @NonNull
    public String sourceName = "";

    @NonNull
    public String sourceType = "";

    public String sourceReference;
    public String license;
    public Long retrievedAt;
    public Long lastVerifiedAt;
    public String notes;
}
