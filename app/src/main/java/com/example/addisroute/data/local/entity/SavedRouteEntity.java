package com.example.addisroute.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "saved_routes",
        foreignKeys = {
                @ForeignKey(
                        entity = StopEntity.class,
                        parentColumns = "stopId",
                        childColumns = "originStopId",
                        onDelete = ForeignKey.NO_ACTION
                ),
                @ForeignKey(
                        entity = StopEntity.class,
                        parentColumns = "stopId",
                        childColumns = "destinationStopId",
                        onDelete = ForeignKey.NO_ACTION
                )
        },
        indices = {
                @Index(value = {"originStopId"}),
                @Index(value = {"destinationStopId"})
        }
)
public class SavedRouteEntity {
    @PrimaryKey
    @NonNull
    public String savedRouteId = "";

    @NonNull
    public String displayName = "";

    @NonNull
    public String originStopId = "";

    @NonNull
    public String destinationStopId = "";

    public String preferredRouteId;
    public long createdAt;
    public long updatedAt;
}
