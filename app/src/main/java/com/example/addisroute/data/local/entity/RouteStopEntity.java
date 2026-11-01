package com.example.addisroute.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;

@Entity(
        tableName = "route_stops",
        primaryKeys = {"routeId", "sequenceNumber"},
        foreignKeys = {
                @ForeignKey(
                        entity = TransportRouteEntity.class,
                        parentColumns = "routeId",
                        childColumns = "routeId",
                        onDelete = ForeignKey.CASCADE
                ),
                @ForeignKey(
                        entity = StopEntity.class,
                        parentColumns = "stopId",
                        childColumns = "stopId",
                        onDelete = ForeignKey.NO_ACTION
                )
        },
        indices = {
                @Index(value = {"stopId"}),
                @Index(value = {"routeId", "stopId"})
        }
)
public class RouteStopEntity {
    @NonNull
    public String routeId = "";

    @NonNull
    public String stopId = "";

    public int sequenceNumber;
}
