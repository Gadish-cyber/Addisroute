package com.example.addisroute.data.local;

import androidx.room.Database;
import androidx.room.RoomDatabase;

import com.example.addisroute.data.local.dao.DataSourceDao;
import com.example.addisroute.data.local.dao.FareRuleDao;
import com.example.addisroute.data.local.dao.RecentSearchDao;
import com.example.addisroute.data.local.dao.RouteStopDao;
import com.example.addisroute.data.local.dao.SavedRouteDao;
import com.example.addisroute.data.local.dao.StopDao;
import com.example.addisroute.data.local.dao.TransportRouteDao;
import com.example.addisroute.data.local.entity.DataSourceEntity;
import com.example.addisroute.data.local.entity.FareRuleEntity;
import com.example.addisroute.data.local.entity.RecentSearchEntity;
import com.example.addisroute.data.local.entity.RouteStopEntity;
import com.example.addisroute.data.local.entity.SavedRouteEntity;
import com.example.addisroute.data.local.entity.StopEntity;
import com.example.addisroute.data.local.entity.TransportRouteEntity;

@Database(
        entities = {
                DataSourceEntity.class,
                StopEntity.class,
                TransportRouteEntity.class,
                RouteStopEntity.class,
                FareRuleEntity.class,
                SavedRouteEntity.class,
                RecentSearchEntity.class
        },
        version = 1,
        exportSchema = true
)
public abstract class AppDatabase extends RoomDatabase {
    public abstract DataSourceDao dataSourceDao();

    public abstract StopDao stopDao();

    public abstract TransportRouteDao transportRouteDao();

    public abstract RouteStopDao routeStopDao();

    public abstract FareRuleDao fareRuleDao();

    public abstract SavedRouteDao savedRouteDao();

    public abstract RecentSearchDao recentSearchDao();
}
