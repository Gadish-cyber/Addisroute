package com.example.addisroute.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "recent_searches",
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
                @Index(value = {"destinationStopId"}),
                @Index(value = {"searchedAt"})
        }
)
public class RecentSearchEntity {
    @PrimaryKey
    @NonNull
    public String searchId = "";

    @NonNull
    public String originStopId = "";

    @NonNull
    public String destinationStopId = "";

    public long searchedAt;
}
