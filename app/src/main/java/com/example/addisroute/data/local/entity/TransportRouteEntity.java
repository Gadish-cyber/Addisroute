package com.example.addisroute.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "transport_routes",
        foreignKeys = @ForeignKey(
                entity = DataSourceEntity.class,
                parentColumns = "sourceId",
                childColumns = "sourceId",
                onDelete = ForeignKey.NO_ACTION
        ),
        indices = {
                @Index(value = {"routeCode"}),
                @Index(value = {"transportMode"}),
                @Index(value = {"sourceId"})
        }
)
public class TransportRouteEntity {
    @PrimaryKey
    @NonNull
    public String routeId = "";

    @NonNull
    public String routeName = "";

    public String routeCode;

    @NonNull
    public String transportMode = "";

    @NonNull
    public String direction = "";

    public String description;
    public boolean isVerified;

    @NonNull
    public String sourceId = "";

    public Long updatedAt;
}
