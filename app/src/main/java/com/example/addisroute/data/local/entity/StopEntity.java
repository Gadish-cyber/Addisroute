package com.example.addisroute.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "stops",
        foreignKeys = @ForeignKey(
                entity = DataSourceEntity.class,
                parentColumns = "sourceId",
                childColumns = "sourceId",
                onDelete = ForeignKey.NO_ACTION
        ),
        indices = {
                @Index(value = {"name"}),
                @Index(value = {"nameEn"}),
                @Index(value = {"nameAm"}),
                @Index(value = {"areaName"}),
                @Index(value = {"sourceId"})
        }
)
public class StopEntity {
    @PrimaryKey
    @NonNull
    public String stopId = "";

    @NonNull
    public String name = "";

    public String nameEn;
    public String nameAm;
    public Double latitude;
    public Double longitude;

    @NonNull
    public String stopType = "";

    public String areaName;
    public boolean isVerified;

    @NonNull
    public String sourceId = "";

    public Long lastVerifiedAt;
    public Long updatedAt;
}
