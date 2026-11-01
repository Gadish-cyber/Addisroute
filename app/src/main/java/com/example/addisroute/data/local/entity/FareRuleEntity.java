package com.example.addisroute.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "fare_rules",
        foreignKeys = {
                @ForeignKey(
                        entity = TransportRouteEntity.class,
                        parentColumns = "routeId",
                        childColumns = "routeId",
                        onDelete = ForeignKey.NO_ACTION
                ),
                @ForeignKey(
                        entity = DataSourceEntity.class,
                        parentColumns = "sourceId",
                        childColumns = "sourceId",
                        onDelete = ForeignKey.NO_ACTION
                )
        },
        indices = {
                @Index(value = {"transportMode"}),
                @Index(value = {"routeId"}),
                @Index(value = {"sourceId"})
        }
)
public class FareRuleEntity {
    @PrimaryKey
    @NonNull
    public String fareRuleId = "";

    @NonNull
    public String transportMode = "";

    public String routeId;

    @NonNull
    public String calculationMethod = "";

    public Long baseFareMinor;
    public String currencyCode;
    public String parameters;

    @NonNull
    public String sourceId = "";

    public long effectiveFrom;
    public Long effectiveUntil;
    public boolean isVerified;
    public Long updatedAt;
}
