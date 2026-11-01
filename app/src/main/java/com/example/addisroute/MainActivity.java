
package com.example.addisroute;

import android.Manifest;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.Editable;
import android.text.TextWatcher;
import android.graphics.Typeface;
import android.content.res.ColorStateList;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.os.LocaleListCompat;

import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {
    private static final String PREFERENCES_NAME = "addisroute_settings";
    private static final String API_BASE_URL_KEY = "api_base_url";
    private static final String SAVED_JOURNEYS_KEY = "saved_journeys";
    private static final String RECENT_JOURNEYS_KEY = "recent_journeys";
    private static final int LOCATION_PERMISSION_REQUEST = 41;

    private enum Page {
        HOME,
        NEARBY,
        SAVED,
        SETTINGS,
        JOURNEY_OPTIONS,
        JOURNEY_STATUS,
        JOURNEY_STEP,
        DATA_SOURCES,
        PRIVACY,
        ABOUT,
        LANGUAGE
    }

    private MaterialAutoCompleteTextView originInput;
    private MaterialAutoCompleteTextView destinationInput;
    private ScrollView homeScroll;
    private View currentPageView;
    private Page currentPage = Page.HOME;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService apiExecutor = Executors.newFixedThreadPool(3);
    private TransitApi transitApi;
    private TransitApi.Stop selectedOrigin;
    private TransitApi.Stop selectedDestination;
    private TransitApi.Journey journeyResult;
    private List<TransitApi.Journey> journeyOptions = List.of();
    private int selectedLegIndex;
    private boolean filterFewestTransfers;
    private String journeyError;
    private boolean journeyLoading;
    private boolean nearbyLoading;
    private String nearbyError;
    private List<TransitApi.NearbyStop> nearbyStops = List.of();
    private Runnable locationTimeout;
    private boolean selectingOriginSuggestion;
    private boolean selectingDestinationSuggestion;
    private int originSearchGeneration;
    private int destinationSearchGeneration;
    private Runnable originSearchTask;
    private Runnable destinationSearchTask;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        originInput = findViewById(R.id.origin_input);
        destinationInput = findViewById(R.id.destination_input);
        transitApi = new TransitApi(getApiBaseUrl());
        configureStopSearch(originInput, true);
        configureStopSearch(destinationInput, false);

        findViewById(R.id.search_button).setOnClickListener(view -> searchJourney());
        findViewById(R.id.use_current_location).setOnClickListener(view -> {
            showPage(Page.NEARBY);
            requestNearbyStops();
        });
        findViewById(R.id.nearby_card).setOnClickListener(view -> showPage(Page.NEARBY));
        findViewById(R.id.nav_nearby).setOnClickListener(view -> showPage(Page.NEARBY));
        findViewById(R.id.saved_card).setOnClickListener(view -> showPage(Page.SAVED));
        findViewById(R.id.nav_saved).setOnClickListener(view -> showPage(Page.SAVED));
        findViewById(R.id.recent_see_all).setOnClickListener(view -> showPage(Page.SAVED));
        findViewById(R.id.recent_journey_card).setOnClickListener(view -> {
            JSONArray recent = readRecentJourneys();
            if (recent != null && recent.length() > 0) {
                openJourney(recent.optJSONObject(0));
            }
        });
        findViewById(R.id.header_settings).setOnClickListener(view -> showPage(Page.SETTINGS));
        findViewById(R.id.nav_settings).setOnClickListener(view -> showPage(Page.SETTINGS));
        homeScroll = findViewById(R.id.home_scroll);
        findViewById(R.id.nav_home).setOnClickListener(view -> showPage(Page.HOME));
        refreshRecentJourneyPreview();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                switch (currentPage) {
                    case HOME:
                        finish();
                        break;
                    case JOURNEY_STEP:
                        showPage(Page.JOURNEY_STATUS);
                        break;
                    case JOURNEY_STATUS:
                        showPage(journeyOptions.isEmpty()
                                ? Page.HOME : Page.JOURNEY_OPTIONS);
                        break;
                    case JOURNEY_OPTIONS:
                        showPage(Page.HOME);
                        break;
                    case DATA_SOURCES:
                    case PRIVACY:
                    case ABOUT:
                    case LANGUAGE:
                        showPage(Page.SETTINGS);
                        break;
                    default:
                        showPage(Page.HOME);
                        break;
                }
            }
        });
    }

    private void searchJourney() {
        String origin = originInput.getText().toString().trim();
        String destination = destinationInput.getText().toString().trim();
        originInput.setError(null);
        destinationInput.setError(null);

        if (TextUtils.isEmpty(origin) || selectedOrigin == null
                || !selectedOrigin.name.equals(origin)) {
            originInput.setError(getString(R.string.stop_not_selected));
            originInput.requestFocus();
            return;
        }
        if (TextUtils.isEmpty(destination) || selectedDestination == null
                || !selectedDestination.name.equals(destination)) {
            destinationInput.setError(getString(R.string.stop_not_selected));
            destinationInput.requestFocus();
            return;
        }
        if (selectedOrigin.id.equals(selectedDestination.id)) {
            destinationInput.setError(getString(R.string.different_stops));
            destinationInput.requestFocus();
            return;
        }

        View focusedView = getCurrentFocus();
        if (focusedView != null) {
            InputMethodManager inputMethodManager =
                    (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (inputMethodManager != null) {
                inputMethodManager.hideSoftInputFromWindow(focusedView.getWindowToken(), 0);
            }
        }
        journeyLoading = true;
        journeyError = null;
        journeyResult = null;
        journeyOptions = List.of();
        filterFewestTransfers = false;
        showPage(Page.JOURNEY_STATUS);
        String originStopId = selectedOrigin.id;
        String destinationStopId = selectedDestination.id;
        String originName = selectedOrigin.name;
        String destinationName = selectedDestination.name;
        apiExecutor.execute(() -> {
            List<TransitApi.Journey> results = null;
            String error = null;
            try {
                results = transitApi.searchJourneys(originStopId, destinationStopId);
            } catch (IOException | JSONException exception) {
                error = getString(R.string.journey_search_failed);
            }
            List<TransitApi.Journey> finalResults = results;
            String finalError = error;
            mainHandler.post(() -> {
                journeyLoading = false;
                journeyOptions = finalResults == null ? List.of() : finalResults;
                journeyResult = journeyOptions.isEmpty() ? null : journeyOptions.get(0);
                journeyError = finalError;
                if (finalError == null) {
                    addRecentJourney(originStopId, originName, destinationStopId, destinationName);
                }
                if (currentPage == Page.JOURNEY_STATUS) {
                    showPage(finalError == null && !journeyOptions.isEmpty()
                            ? Page.JOURNEY_OPTIONS : Page.JOURNEY_STATUS);
                }
            });
        });
    }

    private void configureStopSearch(MaterialAutoCompleteTextView input, boolean isOrigin) {
        ArrayAdapter<TransitApi.Stop> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_dropdown_item_1line);
        input.setAdapter(adapter);
        input.setThreshold(2);
        input.setOnItemClickListener((parent, view, position, id) -> {
            TransitApi.Stop stop = (TransitApi.Stop) parent.getItemAtPosition(position);
            if (isOrigin) {
                selectedOrigin = stop;
                selectingOriginSuggestion = true;
            } else {
                selectedDestination = stop;
                selectingDestinationSuggestion = true;
            }
            input.setText(stop.name, false);
            input.setSelection(stop.name.length());
            input.setError(null);
            if (isOrigin) {
                selectingOriginSuggestion = false;
            } else {
                selectingDestinationSuggestion = false;
            }
        });

        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
                boolean selecting = isOrigin
                        ? selectingOriginSuggestion : selectingDestinationSuggestion;
                if (selecting) {
                    return;
                }

                if (isOrigin) {
                    selectedOrigin = null;
                } else {
                    selectedDestination = null;
                }
                input.setError(null);
                int generation = isOrigin
                        ? ++originSearchGeneration : ++destinationSearchGeneration;
                Runnable previousTask = isOrigin ? originSearchTask : destinationSearchTask;
                if (previousTask != null) {
                    mainHandler.removeCallbacks(previousTask);
                }
                adapter.clear();
                String query = text.toString().trim();
                if (query.length() < 2) {
                    return;
                }

                Runnable searchTask = () ->
                        searchStops(input, adapter, query, isOrigin, generation);
                if (isOrigin) {
                    originSearchTask = searchTask;
                } else {
                    destinationSearchTask = searchTask;
                }
                mainHandler.postDelayed(searchTask, 300);
            }

            @Override
            public void afterTextChanged(Editable text) {}
        });
    }

    private void searchStops(
            MaterialAutoCompleteTextView input,
            ArrayAdapter<TransitApi.Stop> adapter,
            String query,
            boolean isOrigin,
            int generation
    ) {
        apiExecutor.execute(() -> {
            List<TransitApi.Stop> stops = null;
            boolean failed = false;
            try {
                stops = transitApi.searchStops(query);
            } catch (IOException | JSONException exception) {
                failed = true;
            }
            List<TransitApi.Stop> results = stops;
            boolean requestFailed = failed;
            mainHandler.post(() -> {
                int latestGeneration = isOrigin
                        ? originSearchGeneration : destinationSearchGeneration;
                if (isFinishing() || generation != latestGeneration
                        || !input.getText().toString().trim().equals(query)) {
                    return;
                }
                adapter.clear();
                if (requestFailed) {
                    input.setError(getString(R.string.stop_search_failed));
                } else if (results == null || results.isEmpty()) {
                    input.setError(getString(R.string.stop_search_empty));
                } else {
                    adapter.addAll(results);
                    adapter.getFilter().filter("", count -> {
                        if (count > 0 && input.hasFocus()
                                && generation == (isOrigin
                                ? originSearchGeneration : destinationSearchGeneration)
                                && input.getText().toString().trim().equals(query)) {
                            input.showDropDown();
                        }
                    });
                }
            });
        });
    }

    @Override
    protected void onDestroy() {
        if (originSearchTask != null) {
            mainHandler.removeCallbacks(originSearchTask);
        }
        if (destinationSearchTask != null) {
            mainHandler.removeCallbacks(destinationSearchTask);
        }
        if (locationTimeout != null) {
            mainHandler.removeCallbacks(locationTimeout);
        }
        apiExecutor.shutdownNow();
        super.onDestroy();
    }

    private void showPage(Page page) {
        currentPage = page;
        if (currentPageView != null) {
            ((android.view.ViewGroup) currentPageView.getParent()).removeView(currentPageView);
            currentPageView = null;
        }

        homeScroll.setVisibility(page == Page.HOME ? View.VISIBLE : View.GONE);
        if (page != Page.HOME) {
            currentPageView = createPage(page);
            ConstraintLayout.LayoutParams layoutParams =
                    new ConstraintLayout.LayoutParams(
                            ConstraintLayout.LayoutParams.MATCH_PARENT, 0);
            layoutParams.topToTop = ConstraintLayout.LayoutParams.PARENT_ID;
            layoutParams.bottomToTop = R.id.bottom_navigation;
            layoutParams.startToStart = ConstraintLayout.LayoutParams.PARENT_ID;
            layoutParams.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID;
            ConstraintLayout root = findViewById(R.id.main);
            root.addView(currentPageView, layoutParams);
        } else {
            refreshRecentJourneyPreview();
            homeScroll.smoothScrollTo(0, 0);
        }

        Page navigationPage = page == Page.JOURNEY_OPTIONS || page == Page.JOURNEY_STATUS
                || page == Page.JOURNEY_STEP
                ? Page.HOME
                : page == Page.DATA_SOURCES || page == Page.PRIVACY || page == Page.ABOUT
                || page == Page.LANGUAGE ? Page.SETTINGS : page;
        updateNavigation(navigationPage);
    }

    private View createPage(Page page) {
        ScrollView scrollView = new ScrollView(this);
        scrollView.setClipToPadding(false);
        scrollView.setFillViewport(true);
        scrollView.setOverScrollMode(View.OVER_SCROLL_NEVER);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(20), dp(20), dp(28));
        scrollView.addView(content);

        switch (page) {
            case NEARBY:
                buildNearbyPage(content);
                break;
            case SAVED:
                buildSavedPage(content);
                break;
            case SETTINGS:
                buildSettingsPage(content);
                break;
            case JOURNEY_OPTIONS:
                buildJourneyOptionsPage(content);
                break;
            case JOURNEY_STATUS:
                buildJourneyStatusPage(content);
                break;
            case JOURNEY_STEP:
                buildJourneyStepPage(content);
                break;
            case DATA_SOURCES:
                buildDataSourcesPage(content);
                break;
            case PRIVACY:
                buildPrivacyPage(content);
                break;
            case ABOUT:
                buildAboutPage(content);
                break;
            case LANGUAGE:
                buildLanguagePage(content);
                break;
            case HOME:
                throw new IllegalArgumentException("Home uses the existing layout");
        }
        return scrollView;
    }

    private void buildNearbyPage(LinearLayout content) {
        addPageHeader(content, R.string.nearby, R.string.nearby_eyebrow);
        addMessageCard(content, R.color.soft_green, R.string.nearby_page_title,
                R.string.nearby_page_message);
        addActionButton(content, R.string.find_nearby_stops, this::requestNearbyStops);
        if (nearbyLoading) {
            addMessageCard(content, R.color.soft_green, R.string.nearby,
                    R.string.nearby_searching);
        } else if (nearbyError != null) {
            addMessageCard(content, R.color.soft_amber, R.string.nearby_page_title,
                    nearbyError);
        } else if (!nearbyStops.isEmpty()) {
            for (TransitApi.NearbyStop stop : nearbyStops) {
                addNearbyStopCard(content, stop);
            }
        } else {
            addMessageCard(content, R.color.soft_amber, R.string.data_status_title,
                    R.string.data_status_message);
        }
        addActionButton(content, R.string.enter_stop_manually, () -> showPage(Page.HOME));
    }

    private void addNearbyStopCard(LinearLayout parent, TransitApi.NearbyStop stop) {
        MaterialCardView card = createCard(R.color.card_surface);
        LinearLayout inner = cardContent(card);
        addLabel(inner, stop.name);
        String distance = stop.distanceMeters < 1000
                ? getString(R.string.nearby_distance_m, stop.distanceMeters)
                : getString(R.string.nearby_distance_km, stop.distanceMeters / 1000d);
        addBody(inner, distance);
        addActionButton(inner, R.string.select_nearby_stop, () -> {
            selectedOrigin = new TransitApi.Stop(stop.id, stop.name);
            selectingOriginSuggestion = true;
            originInput.setText(stop.name, false);
            selectingOriginSuggestion = false;
            originInput.setError(null);
            showPage(Page.HOME);
        });
        parent.addView(card, pageItemLayout());
    }

    private void requestNearbyStops() {
        nearbyError = null;
        if (!hasLocationPermission()) {
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            }, LOCATION_PERMISSION_REQUEST);
            return;
        }
        getDeviceLocation();
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void getDeviceLocation() {
        LocationManager locationManager =
                (LocationManager) getSystemService(LOCATION_SERVICE);
        if (locationManager == null) {
            showNearbyLocationError(R.string.nearby_location_unavailable);
            return;
        }
        String provider;
        try {
            provider = locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
                    ? LocationManager.NETWORK_PROVIDER
                    : locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
                    ? LocationManager.GPS_PROVIDER : null;
        } catch (SecurityException exception) {
            showNearbyLocationError(R.string.nearby_location_denied);
            return;
        }
        if (provider == null) {
            showNearbyLocationError(R.string.nearby_location_unavailable);
            return;
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                locationManager.getCurrentLocation(
                        provider, null, ContextCompat.getMainExecutor(this), this::loadNearbyStops);
                return;
            }
            LocationListener listener = new LocationListener() {
                @Override
                public void onLocationChanged(Location location) {
                    if (locationTimeout != null) {
                        mainHandler.removeCallbacks(locationTimeout);
                        locationTimeout = null;
                    }
                    loadNearbyStops(location);
                }
            };
            locationManager.requestSingleUpdate(provider, listener, Looper.getMainLooper());
            locationTimeout = () -> showNearbyLocationError(R.string.nearby_location_unavailable);
            mainHandler.postDelayed(locationTimeout, 20_000);
        } catch (SecurityException exception) {
            showNearbyLocationError(R.string.nearby_location_denied);
        }
    }

    private void loadNearbyStops(Location location) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (location == null) {
            showNearbyLocationError(R.string.nearby_location_unavailable);
            return;
        }
        nearbyLoading = true;
        nearbyError = null;
        nearbyStops = List.of();
        if (currentPage == Page.NEARBY) {
            showPage(Page.NEARBY);
        }
        double latitude = location.getLatitude();
        double longitude = location.getLongitude();
        apiExecutor.execute(() -> {
            List<TransitApi.NearbyStop> results = null;
            String error = null;
            try {
                results = transitApi.findNearbyStops(latitude, longitude);
            } catch (IOException | JSONException exception) {
                error = getString(R.string.nearby_search_failed);
            }
            List<TransitApi.NearbyStop> finalResults = results;
            String finalError = error;
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                nearbyLoading = false;
                nearbyError = finalError;
                nearbyStops = finalResults == null ? List.of() : finalResults;
                if (nearbyError == null && nearbyStops.isEmpty()) {
                    nearbyError = getString(R.string.nearby_no_stops);
                }
                if (currentPage == Page.NEARBY) {
                    showPage(Page.NEARBY);
                }
            });
        });
    }

    private void showNearbyLocationError(int message) {
        nearbyLoading = false;
        nearbyError = getString(message);
        if (currentPage == Page.NEARBY) {
            showPage(Page.NEARBY);
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != LOCATION_PERMISSION_REQUEST) {
            return;
        }
        boolean granted = false;
        for (int result : grantResults) {
            granted |= result == PackageManager.PERMISSION_GRANTED;
        }
        if (granted) {
            getDeviceLocation();
        } else {
            showNearbyLocationError(R.string.nearby_location_denied);
        }
    }

    private void buildSavedPage(LinearLayout content) {
        addPageHeader(content, R.string.saved_journeys, R.string.saved_eyebrow);
        JSONArray savedJourneys = readSavedJourneys();
        if (savedJourneys == null) {
            addMessageCard(content, R.color.soft_amber, R.string.saved_journeys,
                    R.string.saved_load_failed);
        } else if (savedJourneys.length() == 0) {
            addMessageCard(content, R.color.soft_green, R.string.saved_page_title,
                    R.string.saved_page_message);
        } else {
            for (int i = 0; i < savedJourneys.length(); i++) {
                JSONObject saved = savedJourneys.optJSONObject(i);
                if (saved == null) {
                    continue;
                }
                addSavedJourneyCard(content, saved);
            }
        }
        addLabel(content, getString(R.string.recent_journeys));
        JSONArray recentJourneys = readRecentJourneys();
        if (recentJourneys == null) {
            addMessageCard(content, R.color.soft_amber, R.string.recent_journeys,
                    R.string.saved_load_failed);
        } else if (recentJourneys.length() == 0) {
            addBody(content, R.string.recent_empty);
        } else {
            for (int i = 0; i < recentJourneys.length(); i++) {
                JSONObject recent = recentJourneys.optJSONObject(i);
                if (recent != null) {
                    addRecentJourneyCard(content, recent);
                }
            }
        }
        addActionButton(content, R.string.plan_a_journey, () -> showPage(Page.HOME));
    }

    private void addRecentJourneyCard(LinearLayout parent, JSONObject recent) {
        MaterialCardView card = createCard(R.color.card_surface);
        LinearLayout inner = cardContent(card);
        addLabel(inner, recent.optString("originName") + " → "
                + recent.optString("destinationName"));
        addBody(inner, R.string.recent_open_hint);
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(view -> openJourney(recent));
        parent.addView(card, pageItemLayout());
    }

    private void addSavedJourneyCard(LinearLayout parent, JSONObject saved) {
        String originId = saved.optString("originStopId");
        String originName = saved.optString("originName");
        String destinationId = saved.optString("destinationStopId");
        String destinationName = saved.optString("destinationName");

        MaterialCardView card = createCard(R.color.card_surface);
        LinearLayout inner = cardContent(card);
        String label = saved.optString("label", "");
        addLabel(inner, label.isBlank()
                ? originName + " → " + destinationName : label);
        addBody(inner, originName + " → " + destinationName);
        addBody(inner, getString(R.string.saved_journey_hint));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        MaterialButton openButton = new MaterialButton(this);
        openButton.setText(R.string.open_journey);
        openButton.setAllCaps(false);
        openButton.setTextSize(12);
        openButton.setCornerRadius(dp(10));
        openButton.setBackgroundTintList(ColorStateList.valueOf(color(R.color.brand_green)));
        LinearLayout.LayoutParams openParams = new LinearLayout.LayoutParams(0, dp(42), 1f);
        openParams.setMarginEnd(dp(8));
        actions.addView(openButton, openParams);

        MaterialButton renameButton = new MaterialButton(this);
        renameButton.setText(R.string.rename_saved_journey);
        renameButton.setAllCaps(false);
        renameButton.setTextSize(12);
        renameButton.setCornerRadius(dp(10));
        renameButton.setBackgroundTintList(ColorStateList.valueOf(color(R.color.card_surface)));
        renameButton.setTextColor(color(R.color.brand_green));
        renameButton.setStrokeColor(ColorStateList.valueOf(color(R.color.card_stroke)));
        renameButton.setStrokeWidth(dp(1));
        actions.addView(renameButton, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(42)));
        LinearLayout.LayoutParams removeParams = pageItemLayout();
        removeParams.topMargin = dp(4);
        TextView removeButton = new TextView(this);
        removeButton.setText(R.string.remove_saved_journey);
        removeButton.setTextColor(color(R.color.text_muted));
        removeButton.setTextSize(12);
        removeButton.setGravity(android.view.Gravity.CENTER);
        removeButton.setPadding(dp(8), dp(6), dp(8), dp(6));
        removeButton.setClickable(true);
        removeButton.setFocusable(true);
        removeButton.setBackground(getDrawable(android.R.drawable.list_selector_background));
        LinearLayout.LayoutParams actionsParams = pageItemLayout();
        actionsParams.topMargin = dp(8);
        inner.addView(actions, actionsParams);
        inner.addView(removeButton, removeParams);
        parent.addView(card, pageItemLayout());

        openButton.setOnClickListener(view -> openJourney(saved));
        renameButton.setOnClickListener(view -> renameSavedJourney(saved));
        removeButton.setOnClickListener(view -> confirmRemoveSavedJourney(originId, destinationId));
    }

    private JSONArray readRecentJourneys() {
        String recent = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
                .getString(RECENT_JOURNEYS_KEY, "[]");
        try {
            return new JSONArray(recent);
        } catch (JSONException exception) {
            return null;
        }
    }

    private void addRecentJourney(
            String originId, String originName, String destinationId, String destinationName) {
        JSONArray recent = readRecentJourneys();
        if (recent == null) {
            Toast.makeText(this, R.string.saved_load_failed, Toast.LENGTH_LONG).show();
            return;
        }
        JSONArray updated = new JSONArray();
        try {
            updated.put(new JSONObject()
                    .put("originStopId", originId)
                    .put("originName", originName)
                    .put("destinationStopId", destinationId)
                    .put("destinationName", destinationName));
            for (int i = 0; i < recent.length() && updated.length() < 10; i++) {
                JSONObject item = recent.optJSONObject(i);
                if (item == null
                        || (originId.equals(item.optString("originStopId"))
                        && destinationId.equals(item.optString("destinationStopId")))) {
                    continue;
                }
                updated.put(item);
            }
            getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit()
                    .putString(RECENT_JOURNEYS_KEY, updated.toString())
                    .apply();
            refreshRecentJourneyPreview();
        } catch (JSONException exception) {
            Toast.makeText(this, R.string.saved_write_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void refreshRecentJourneyPreview() {
        TextView recentText = findViewById(R.id.recent_journey_text);
        if (recentText == null) {
            return;
        }
        JSONArray recent = readRecentJourneys();
        JSONObject latest = recent == null ? null : recent.optJSONObject(0);
        if (latest == null) {
            recentText.setText(recent == null
                    ? R.string.saved_load_failed : R.string.recent_empty);
            findViewById(R.id.recent_journey_card).setClickable(false);
            return;
        }
        recentText.setText(latest.optString("originName") + " → "
                + latest.optString("destinationName"));
        findViewById(R.id.recent_journey_card).setClickable(true);
    }

    private void openJourney(JSONObject saved) {
        if (saved == null) {
            return;
        }
        String originId = saved.optString("originStopId");
        String originName = saved.optString("originName");
        String destinationId = saved.optString("destinationStopId");
        String destinationName = saved.optString("destinationName");
        if (TextUtils.isEmpty(originId) || TextUtils.isEmpty(destinationId)
                || TextUtils.isEmpty(originName) || TextUtils.isEmpty(destinationName)) {
            Toast.makeText(this, R.string.saved_load_failed, Toast.LENGTH_LONG).show();
            return;
        }
        selectedOrigin = new TransitApi.Stop(originId, originName);
        selectedDestination = new TransitApi.Stop(destinationId, destinationName);
        selectingOriginSuggestion = true;
        originInput.setText(originName, false);
        selectingOriginSuggestion = false;
        selectingDestinationSuggestion = true;
        destinationInput.setText(destinationName, false);
        selectingDestinationSuggestion = false;
        searchJourney();
    }

    private JSONArray readSavedJourneys() {
        String saved = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
                .getString(SAVED_JOURNEYS_KEY, "[]");
        try {
            return new JSONArray(saved);
        } catch (JSONException exception) {
            return null;
        }
    }

    private void saveJourney() {
        if (selectedOrigin == null || selectedDestination == null) {
            return;
        }
        JSONArray savedJourneys = readSavedJourneys();
        if (savedJourneys == null) {
            Toast.makeText(this, R.string.saved_load_failed, Toast.LENGTH_LONG).show();
            return;
        }
        for (int i = 0; i < savedJourneys.length(); i++) {
            JSONObject item = savedJourneys.optJSONObject(i);
            if (item != null
                    && selectedOrigin.id.equals(item.optString("originStopId"))
                    && selectedDestination.id.equals(item.optString("destinationStopId"))) {
                Toast.makeText(this, R.string.journey_already_saved, Toast.LENGTH_SHORT).show();
                return;
            }
        }
        EditText nameInput = new EditText(this);
        nameInput.setSingleLine(true);
        nameInput.setHint(R.string.saved_journey_name_hint);
        nameInput.setText(selectedOrigin.name + " → " + selectedDestination.name);
        nameInput.setSelection(nameInput.length());
        nameInput.setPadding(dp(24), dp(12), dp(24), dp(8));
        new AlertDialog.Builder(this)
                .setTitle(R.string.save_journey)
                .setMessage(R.string.save_journey_prompt)
                .setView(nameInput)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save_journey, (dialog, which) ->
                        persistSavedJourney(savedJourneys, nameInput.getText().toString().trim()))
                .show();
    }

    private void persistSavedJourney(JSONArray savedJourneys, String label) {
        try {
            JSONObject item = new JSONObject()
                    .put("originStopId", selectedOrigin.id)
                    .put("originName", selectedOrigin.name)
                    .put("destinationStopId", selectedDestination.id)
                    .put("destinationName", selectedDestination.name)
                    .put("label", label.isBlank()
                            ? selectedOrigin.name + " → " + selectedDestination.name : label);
            savedJourneys.put(item);
            getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit()
                    .putString(SAVED_JOURNEYS_KEY, savedJourneys.toString())
                    .apply();
            Toast.makeText(this, R.string.journey_saved, Toast.LENGTH_SHORT).show();
        } catch (JSONException exception) {
            Toast.makeText(this, R.string.saved_write_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void renameSavedJourney(JSONObject saved) {
        JSONArray journeys = readSavedJourneys();
        if (journeys == null) {
            Toast.makeText(this, R.string.saved_load_failed, Toast.LENGTH_LONG).show();
            return;
        }
        EditText nameInput = new EditText(this);
        nameInput.setSingleLine(true);
        nameInput.setText(saved.optString("label",
                saved.optString("originName") + " → " + saved.optString("destinationName")));
        nameInput.setSelection(nameInput.length());
        nameInput.setPadding(dp(24), dp(12), dp(24), dp(8));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.rename_saved_journey)
                .setView(nameInput)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save_changes, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> {
                    String label = nameInput.getText().toString().trim();
                    if (label.isEmpty()) {
                        nameInput.setError(getString(R.string.saved_journey_name_required));
                        return;
                    }
                    for (int i = 0; i < journeys.length(); i++) {
                        JSONObject item = journeys.optJSONObject(i);
                        if (item != null
                                && saved.optString("originStopId")
                                .equals(item.optString("originStopId"))
                                && saved.optString("destinationStopId")
                                .equals(item.optString("destinationStopId"))) {
                            item.remove("label");
                            try {
                                item.put("label", label);
                            } catch (JSONException exception) {
                                Toast.makeText(this, R.string.saved_write_failed,
                                        Toast.LENGTH_LONG).show();
                                return;
                            }
                        }
                    }
                    getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit()
                            .putString(SAVED_JOURNEYS_KEY, journeys.toString())
                            .apply();
                    dialog.dismiss();
                    showPage(Page.SAVED);
                }));
        dialog.show();
    }

    private void confirmRemoveSavedJourney(String originId, String destinationId) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.delete_saved_title)
                .setMessage(R.string.delete_saved_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.remove_saved_journey,
                        (dialog, which) -> removeSavedJourney(originId, destinationId))
                .show();
    }

    private void removeSavedJourney(String originId, String destinationId) {
        JSONArray savedJourneys = readSavedJourneys();
        if (savedJourneys == null) {
            Toast.makeText(this, R.string.saved_load_failed, Toast.LENGTH_LONG).show();
            return;
        }
        JSONArray remaining = new JSONArray();
        for (int i = 0; i < savedJourneys.length(); i++) {
            JSONObject item = savedJourneys.optJSONObject(i);
            if (item != null
                    && !(originId.equals(item.optString("originStopId"))
                    && destinationId.equals(item.optString("destinationStopId")))) {
                remaining.put(item);
            }
        }
        getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit()
                .putString(SAVED_JOURNEYS_KEY, remaining.toString())
                .apply();
        showPage(Page.SAVED);
    }

    private void buildSettingsPage(LinearLayout content) {
        addPageHeader(content, R.string.settings_title, R.string.settings_eyebrow);

        MaterialCardView languageCard = createCard(R.color.card_surface);
        LinearLayout languageContent = cardContent(languageCard);
        addLabel(languageContent, R.string.language_section);
        addBody(languageContent, R.string.language_description);
        TextView languageChoice = addBody(languageContent, R.string.change_language);
        languageChoice.setTextColor(color(R.color.brand_green));
        languageChoice.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        languageCard.setClickable(true);
        languageCard.setFocusable(true);
        languageCard.setForeground(getDrawable(android.R.drawable.list_selector_background));
        languageCard.setOnClickListener(view -> showPage(Page.LANGUAGE));
        content.addView(languageCard, pageItemLayout());

        addSettingsLink(content, R.string.data_sources_title, R.string.data_sources_summary,
                Page.DATA_SOURCES);
        addSettingsLink(content, R.string.privacy_section, R.string.privacy_message, Page.PRIVACY);
        MaterialCardView backendCard = createCard(R.color.card_surface);
        LinearLayout backendContent = cardContent(backendCard);
        addLabel(backendContent, R.string.backend_address_title);
        addBody(backendContent, R.string.backend_address_message);
        TextView backendAddress = addBody(backendContent, getApiBaseUrl());
        backendAddress.setTextColor(color(R.color.brand_green));
        backendAddress.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        backendCard.setClickable(true);
        backendCard.setFocusable(true);
        backendCard.setOnClickListener(view -> editBackendAddress());
        content.addView(backendCard, pageItemLayout());
        addSettingsLink(content, R.string.about_app, R.string.about_app_message, Page.ABOUT);
        addActionButton(content, R.string.clear_recent_journeys, this::confirmClearRecentJourneys);
    }

    private void addSettingsLink(LinearLayout parent, int title, int description, Page page) {
        MaterialCardView card = createCard(R.color.card_surface);
        LinearLayout inner = cardContent(card);
        addLabel(inner, title);
        addBody(inner, description);
        card.setClickable(true);
        card.setFocusable(true);
        card.setForeground(getDrawable(android.R.drawable.list_selector_background));
        card.setOnClickListener(view -> showPage(page));
        parent.addView(card, pageItemLayout());
    }

    private void confirmClearRecentJourneys() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.clear_recent_title)
                .setMessage(R.string.clear_recent_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.clear_recent_journeys, (dialog, which) -> {
                    getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit()
                            .putString(RECENT_JOURNEYS_KEY, "[]")
                            .apply();
                    refreshRecentJourneyPreview();
                    showPage(Page.SETTINGS);
                })
                .show();
    }

    private String getApiBaseUrl() {
        return getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
                .getString(API_BASE_URL_KEY, getString(R.string.api_base_url));
    }

    private void editBackendAddress() {
        EditText addressInput = new EditText(this);
        addressInput.setSingleLine(true);
        addressInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addressInput.setHint(R.string.backend_address_hint);
        addressInput.setText(getApiBaseUrl());
        addressInput.setSelection(addressInput.length());
        int horizontalPadding = dp(24);
        addressInput.setPadding(horizontalPadding, dp(12), horizontalPadding, dp(8));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.backend_address_title)
                .setMessage(R.string.backend_address_hint)
                .setView(addressInput)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.test_and_save, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> testAndSaveBackendAddress(
                        addressInput.getText().toString(), dialog)));
        dialog.show();
    }

    private void testAndSaveBackendAddress(String address, AlertDialog dialog) {
        final String normalizedAddress;
        try {
            URI uri = new URI(address.trim());
            String scheme = uri.getScheme();
            if (uri.getHost() == null || uri.getRawUserInfo() != null
                    || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || (uri.getRawPath() != null && !uri.getRawPath().isEmpty()
                    && !"/".equals(uri.getRawPath()))
                    || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) {
                throw new URISyntaxException(address, "Enter a base URL such as http://192.168.1.10:8080");
            }
            normalizedAddress = uri.getScheme() + "://" + uri.getRawAuthority();
        } catch (URISyntaxException exception) {
            Toast.makeText(this, R.string.invalid_backend_address, Toast.LENGTH_LONG).show();
            return;
        }

        Toast.makeText(this, R.string.testing_backend, Toast.LENGTH_SHORT).show();
        TransitApi candidateApi = new TransitApi(normalizedAddress);
        apiExecutor.execute(() -> {
            boolean connected;
            try {
                candidateApi.searchStops("Ayat");
                connected = true;
            } catch (IOException | JSONException exception) {
                connected = false;
            }
            boolean reachable = connected;
            mainHandler.post(() -> {
                if (isFinishing()) {
                    return;
                }
                if (!reachable) {
                    Toast.makeText(this, R.string.backend_connection_failed, Toast.LENGTH_LONG).show();
                    return;
                }
                getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit()
                        .putString(API_BASE_URL_KEY, normalizedAddress)
                        .apply();
                transitApi = candidateApi;
                dialog.dismiss();
                if (currentPage == Page.SETTINGS) {
                    showPage(Page.SETTINGS);
                }
                Toast.makeText(this, R.string.backend_connection_saved, Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void buildJourneyStatusPage(LinearLayout content) {
        addPageHeader(content, R.string.journey_status_title, R.string.journey_status_eyebrow);
        addMessageCard(content, R.color.card_surface, R.string.from_label,
                selectedOrigin == null ? originInput.getText().toString().trim() : selectedOrigin.name);
        addMessageCard(content, R.color.card_surface, R.string.to_label,
                selectedDestination == null
                        ? destinationInput.getText().toString().trim() : selectedDestination.name);
        if (journeyLoading) {
            addMessageCard(content, R.color.soft_green, R.string.journey_status_title,
                    R.string.journey_loading);
        } else if (journeyError != null) {
            addMessageCard(content, R.color.soft_amber, R.string.data_unavailable_title,
                    journeyError);
        } else if (journeyResult == null) {
            addMessageCard(content, R.color.soft_amber, R.string.no_journey_title,
                    R.string.data_unavailable_message);
        } else {
            addMessageCard(content, R.color.soft_green, R.string.journey_found_title,
                    getString(R.string.journey_summary,
                            journeyResult.stopCount, journeyResult.transferCount));
            for (int i = 0; i < journeyResult.legs.size(); i++) {
                TransitApi.Leg leg = journeyResult.legs.get(i);
                String title = leg.routeCode.isEmpty()
                        ? leg.routeName
                        : leg.routeName + " · " + getString(R.string.route_code_format, leg.routeCode);
                MaterialCardView card = createCard(R.color.card_surface);
                LinearLayout inner = cardContent(card);
                addLabel(inner, getString(R.string.journey_leg_number, i + 1));
                addBody(inner, title);
                addBody(inner, getString(R.string.journey_leg_stops, leg.stopCount));
                if (!leg.stopNames.isEmpty()) {
                    addBody(inner, getString(R.string.stop_sequence,
                            TextUtils.join(" → ", leg.stopNames)));
                }
                card.setClickable(true);
                card.setFocusable(true);
                card.setForeground(getDrawable(android.R.drawable.list_selector_background));
                int legIndex = i;
                card.setOnClickListener(view -> {
                    selectedLegIndex = legIndex;
                    showPage(Page.JOURNEY_STEP);
                });
                content.addView(card, pageItemLayout());
            }
            if (journeyOptions.size() > 1) {
                addActionButton(content, R.string.back_to_options,
                        () -> showPage(Page.JOURNEY_OPTIONS));
            }
            addActionButton(content, R.string.save_journey, this::saveJourney);
        }
        addActionButton(content, R.string.edit_journey, () -> showPage(Page.HOME));
    }

    private void buildJourneyOptionsPage(LinearLayout content) {
        addPageHeader(content, R.string.journey_options_title, R.string.journey_options_eyebrow);
        addBody(content, R.string.journey_options_subtitle);
        addMessageCard(content, R.color.card_surface, R.string.from_label,
                selectedOrigin == null ? "" : selectedOrigin.name);
        addMessageCard(content, R.color.card_surface, R.string.to_label,
                selectedDestination == null ? "" : selectedDestination.name);
        addActionButton(content, R.string.edit_journey, () -> showPage(Page.HOME));

        LinearLayout filters = new LinearLayout(this);
        filters.setOrientation(LinearLayout.HORIZONTAL);
        MaterialButton recommended = createFilterButton(
                R.string.recommended, !filterFewestTransfers);
        MaterialButton fewestTransfers = createFilterButton(
                R.string.fewest_transfers, filterFewestTransfers);
        LinearLayout.LayoutParams filterParams = new LinearLayout.LayoutParams(0, dp(44), 1f);
        filterParams.setMarginEnd(dp(6));
        filters.addView(recommended, filterParams);
        LinearLayout.LayoutParams secondFilterParams =
                new LinearLayout.LayoutParams(0, dp(44), 1f);
        secondFilterParams.setMarginStart(dp(6));
        filters.addView(fewestTransfers, secondFilterParams);
        content.addView(filters, pageItemLayout());
        recommended.setOnClickListener(view -> {
            filterFewestTransfers = false;
            showPage(Page.JOURNEY_OPTIONS);
        });
        fewestTransfers.setOnClickListener(view -> {
            filterFewestTransfers = true;
            showPage(Page.JOURNEY_OPTIONS);
        });

        addBody(content, R.string.journey_ranking_disclaimer);
        addLabel(content, R.string.available_journeys);
        int minimumTransfers = journeyOptions.stream()
                .mapToInt(option -> option.transferCount)
                .min()
                .orElse(0);
        for (int i = 0; i < journeyOptions.size(); i++) {
            TransitApi.Journey option = journeyOptions.get(i);
            if (filterFewestTransfers && option.transferCount != minimumTransfers) {
                continue;
            }
            addJourneyOptionCard(content, option, i);
        }
        addMessageCard(content, R.color.soft_amber, R.string.fare_duration_title,
                R.string.fare_duration_unavailable);
        addMessageCard(content, R.color.soft_amber, R.string.data_status_title,
                R.string.verified_data_hint);
        addActionButton(content, R.string.data_sources_title,
                () -> showPage(Page.DATA_SOURCES));
    }

    private MaterialButton createFilterButton(int label, boolean selected) {
        MaterialButton button = new MaterialButton(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(13);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setCornerRadius(dp(22));
        button.setBackgroundTintList(ColorStateList.valueOf(color(
                selected ? R.color.brand_green : R.color.card_surface)));
        button.setTextColor(color(selected ? R.color.white : R.color.brand_green));
        if (!selected) {
            button.setStrokeColor(ColorStateList.valueOf(color(R.color.card_stroke)));
            button.setStrokeWidth(dp(1));
        }
        return button;
    }

    private void addJourneyOptionCard(
            LinearLayout parent, TransitApi.Journey option, int optionIndex) {
        MaterialCardView card = createCard(R.color.card_surface);
        LinearLayout inner = cardContent(card);
        String transferLabel = option.transferCount == 0
                ? getString(R.string.direct_journey)
                : getString(R.string.transfer_count, option.transferCount);
        addLabel(inner, optionIndex == 0
                ? getString(R.string.recommended_option, transferLabel) : transferLabel);
        String originName = selectedOrigin == null ? "" : selectedOrigin.name;
        String destinationName = selectedDestination == null ? "" : selectedDestination.name;
        addLabel(inner, originName + " → " + destinationName);

        List<String> routes = new java.util.ArrayList<>();
        List<String> viaStops = new java.util.ArrayList<>();
        for (TransitApi.Leg leg : option.legs) {
            String route = leg.routeCode.isEmpty()
                    ? leg.routeName
                    : leg.routeName + " · " + getString(R.string.route_code_format, leg.routeCode);
            routes.add(route);
            for (String stopName : leg.stopNames) {
                if (!viaStops.contains(stopName)) {
                    viaStops.add(stopName);
                }
            }
        }
        addBody(inner, TextUtils.join(" → ", routes));
        addBody(inner, getString(R.string.journey_summary,
                option.stopCount, option.transferCount));
        if (!viaStops.isEmpty()) {
            addBody(inner, getString(R.string.option_via,
                    TextUtils.join(" · ", viaStops)));
        }
        addBody(inner, R.string.fare_duration_unavailable);
        card.setClickable(true);
        card.setFocusable(true);
        card.setForeground(getDrawable(android.R.drawable.list_selector_background));
        card.setOnClickListener(view -> {
            journeyResult = option;
            showPage(Page.JOURNEY_STATUS);
        });
        parent.addView(card, pageItemLayout());
    }

    private void buildJourneyStepPage(LinearLayout content) {
        if (journeyResult == null || selectedLegIndex < 0
                || selectedLegIndex >= journeyResult.legs.size()) {
            addPageHeader(content, R.string.step_details_title, R.string.journey_status_eyebrow);
            addMessageCard(content, R.color.soft_amber, R.string.data_unavailable_title,
                    R.string.data_unavailable_message);
            addActionButton(content, R.string.back_to_journey, () -> showPage(Page.JOURNEY_STATUS));
            return;
        }
        TransitApi.Leg leg = journeyResult.legs.get(selectedLegIndex);
        addPageHeader(content, R.string.step_details_title, R.string.journey_status_eyebrow);
        addBody(content, getString(R.string.journey_leg_number, selectedLegIndex + 1));
        addMessageCard(content, R.color.soft_green, R.string.route_details_title,
                leg.routeCode.isEmpty() ? leg.routeName
                        : leg.routeName + " · " + getString(R.string.route_code_format, leg.routeCode));
        addMessageCard(content, R.color.card_surface, R.string.route_stops_title,
                getString(R.string.journey_leg_stops, leg.stopCount));
        addLabel(content, R.string.stop_sequence_title);
        for (int i = 0; i < leg.stopNames.size(); i++) {
            addMessageCard(content, i == 0 || i == leg.stopNames.size() - 1
                            ? R.color.soft_green : R.color.card_surface,
                    getString(R.string.step_stop_number, i + 1), leg.stopNames.get(i));
        }
        addActionButton(content, R.string.back_to_journey, () -> showPage(Page.JOURNEY_STATUS));
    }

    private void buildDataSourcesPage(LinearLayout content) {
        addPageHeader(content, R.string.data_sources_title, R.string.data_sources_eyebrow);
        addMessageCard(content, R.color.soft_green, R.string.data_status_title,
                R.string.data_status_message);
        addMessageCard(content, R.color.card_surface, R.string.data_source_routes_title,
                R.string.data_source_routes_message);
        addMessageCard(content, R.color.card_surface, R.string.data_source_coverage_title,
                R.string.data_source_coverage_message);
        addMessageCard(content, R.color.soft_amber, R.string.data_limitations_title,
                R.string.data_limitations_message);
        addActionButton(content, R.string.settings_title, () -> showPage(Page.SETTINGS));
    }

    private void buildPrivacyPage(LinearLayout content) {
        addPageHeader(content, R.string.privacy_section, R.string.privacy_eyebrow);
        addMessageCard(content, R.color.soft_green, R.string.location_use_title,
                R.string.privacy_message);
        addMessageCard(content, R.color.card_surface, R.string.location_permission_title,
                R.string.location_permission_message);
        addMessageCard(content, R.color.card_surface, R.string.local_storage_title,
                R.string.local_storage_message);
        addActionButton(content, R.string.settings_title, () -> showPage(Page.SETTINGS));
    }

    private void buildAboutPage(LinearLayout content) {
        addPageHeader(content, R.string.about_app, R.string.about_eyebrow);
        addMessageCard(content, R.color.soft_green, R.string.app_name, R.string.about_app_message);
        addMessageCard(content, R.color.card_surface, R.string.data_source_routes_title,
                R.string.license_message);
        addActionButton(content, R.string.data_sources_title, () -> showPage(Page.DATA_SOURCES));
    }

    private void buildLanguagePage(LinearLayout content) {
        addPageHeader(content, R.string.language_section, R.string.language_eyebrow);
        addBody(content, R.string.language_description);
        addLanguageChoice(content, R.string.language_english, "en");
        addLanguageChoice(content, R.string.language_amharic, "am");
    }

    private void addLanguageChoice(LinearLayout parent, int label, String languageTag) {
        MaterialCardView card = createCard(R.color.card_surface);
        LinearLayout inner = cardContent(card);
        addLabel(inner, label);
        card.setClickable(true);
        card.setFocusable(true);
        card.setForeground(getDrawable(android.R.drawable.list_selector_background));
        card.setOnClickListener(view -> AppCompatDelegate.setApplicationLocales(
                LocaleListCompat.forLanguageTags(languageTag)));
        parent.addView(card, pageItemLayout());
    }

    private void chooseLanguage() {
        String[] languages = {
                getString(R.string.language_english),
                getString(R.string.language_amharic)
        };
        new AlertDialog.Builder(this)
                .setTitle(R.string.language_section)
                .setItems(languages, (dialog, which) ->
                        AppCompatDelegate.setApplicationLocales(
                                LocaleListCompat.forLanguageTags(which == 0 ? "en" : "am")))
                .show();
    }

    private void addPageHeader(LinearLayout parent, int title, int eyebrow) {
        TextView eyebrowView = new TextView(this);
        eyebrowView.setText(eyebrow);
        eyebrowView.setTextColor(color(R.color.brand_green));
        eyebrowView.setTextSize(11);
        eyebrowView.setLetterSpacing(0.08f);
        eyebrowView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        parent.addView(eyebrowView);

        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextColor(color(R.color.text_primary));
        titleView.setTextSize(25);
        titleView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        LinearLayout.LayoutParams titleParams = pageItemLayout();
        titleParams.topMargin = dp(6);
        parent.addView(titleView, titleParams);
    }

    private void addMessageCard(LinearLayout parent, int background, int title, int message) {
        addMessageCard(parent, background, getString(title), getString(message));
    }

    private void addMessageCard(LinearLayout parent, int background, int title, String message) {
        MaterialCardView card = createCard(background);
        LinearLayout inner = cardContent(card);
        addLabel(inner, title);
        addBody(inner, message);
        parent.addView(card, pageItemLayout());
    }

    private void addMessageCard(LinearLayout parent, int background, int title, CharSequence message) {
        addMessageCard(parent, background, getString(title), message.toString());
    }

    private void addMessageCard(LinearLayout parent, int background, String title, String message) {
        MaterialCardView card = createCard(background);
        LinearLayout inner = cardContent(card);
        TextView label = new TextView(this);
        label.setText(title);
        label.setTextColor(color(R.color.text_muted));
        label.setTextSize(11);
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        inner.addView(label);
        addBody(inner, message);
        parent.addView(card, pageItemLayout());
    }

    private MaterialCardView createCard(int background) {
        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(color(background));
        card.setRadius(dp(16));
        card.setCardElevation(0);
        if (background == R.color.card_surface) {
            card.setStrokeColor(color(R.color.card_stroke));
            card.setStrokeWidth(dp(1));
        }
        return card;
    }

    private LinearLayout cardContent(MaterialCardView card) {
        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(16), dp(15), dp(16), dp(15));
        card.addView(inner);
        return inner;
    }

    private TextView addLabel(LinearLayout parent, int text) {
        return addLabel(parent, getString(text));
    }

    private TextView addLabel(LinearLayout parent, String text) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextColor(color(R.color.text_primary));
        label.setTextSize(15);
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        parent.addView(label);
        return label;
    }

    private TextView addBody(LinearLayout parent, int text) {
        return addBody(parent, getString(text));
    }

    private TextView addBody(LinearLayout parent, String text) {
        TextView body = new TextView(this);
        body.setText(text);
        body.setTextColor(color(R.color.text_muted));
        body.setTextSize(13);
        body.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams params = pageItemLayout();
        params.topMargin = dp(6);
        parent.addView(body, params);
        return body;
    }

    private MaterialButton addActionButton(LinearLayout parent, int text, Runnable action) {
        MaterialButton button = new MaterialButton(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setCornerRadius(dp(13));
        button.setBackgroundTintList(ColorStateList.valueOf(color(R.color.brand_green)));
        button.setOnClickListener(view -> action.run());
        LinearLayout.LayoutParams params = pageItemLayout();
        params.topMargin = dp(14);
        parent.addView(button, params);
        return button;
    }

    private void updateNavigation(Page selectedPage) {
        int[] navigationIds = {R.id.nav_home, R.id.nav_nearby, R.id.nav_saved, R.id.nav_settings};
        for (int id : navigationIds) {
            LinearLayout item = findViewById(id);
            boolean selected = (id == R.id.nav_home && selectedPage == Page.HOME)
                    || (id == R.id.nav_nearby && selectedPage == Page.NEARBY)
                    || (id == R.id.nav_saved && selectedPage == Page.SAVED)
                    || (id == R.id.nav_settings && selectedPage == Page.SETTINGS);
            int tint = color(selected ? R.color.brand_green : R.color.text_muted);
            ImageView icon = (ImageView) item.getChildAt(0);
            TextView label = (TextView) item.getChildAt(1);
            icon.setImageTintList(ColorStateList.valueOf(tint));
            label.setTextColor(tint);
            label.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    private LinearLayout.LayoutParams pageItemLayout() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(12);
        return params;
    }

    private int color(int resource) {
        return ContextCompat.getColor(this, resource);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}