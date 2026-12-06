/*  Copyright (C) 2022-2026 Daniele Gobbetti, Enrico Brambilla, José Rebelo,
    TylerWilliamson, Thomas Kuehne

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */

package nodomain.freeyourgadget.gadgetbridge.externalevents;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Objects;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.model.WeatherSpec;
import nodomain.freeyourgadget.gadgetbridge.model.weather.GenericWeatherStatus;
import nodomain.freeyourgadget.gadgetbridge.model.weather.WeatherRepository;
import nodomain.freeyourgadget.gadgetbridge.service.DeviceCommunicationService;
import org.still.companion.StillWeatherPolicy;
import org.still.companion.DashboardWeatherInput;
import org.still.companion.DashboardWeatherInputJson;
import nodomain.freeyourgadget.gadgetbridge.BuildConfig;
import java.time.ZoneId;

public class GenericWeatherReceiver extends BroadcastReceiver {
    private static final Logger LOG = LoggerFactory.getLogger(GenericWeatherReceiver.class);

    public final static String ACTION_GENERIC_WEATHER = "nodomain.freeyourgadget.gadgetbridge.ACTION_GENERIC_WEATHER";
    public final static String EXTRA_WEATHER_GZ = "WeatherGz";
    public final static String EXTRA_WEATHER_JSON = "WeatherJson";
    public final static String EXTRA_WEATHER_SECONDARY_JSON = "WeatherSecondaryJson";

    @Override
    public void onReceive(final Context context, final Intent intent) {
        if (intent == null) {
            LOG.warn("Intent is null");
            return;
        }

        if (!ACTION_GENERIC_WEATHER.equals(intent.getAction())) {
            LOG.warn("Unknown action {}", intent.getAction());
            return;
        }

        // Keep the receiver discoverable for compatible senders; mainline users opt in before intake.
        if (!StillWeatherPolicy.acceptGenericWeather(context)) return;

        final WeatherRepository repository = GBApplication.app().getWeatherRepository();
        try {
            final Bundle bundle = intent.getExtras();
            if (bundle == null) return;
            final ArrayList<WeatherSpec> weathers = new ArrayList<>();
            JSONObject primaryJson = null;
            final long receivedAt = System.currentTimeMillis() / 1000L;

            if (bundle.containsKey(EXTRA_WEATHER_GZ)) {
                LOG.debug("use extra {}", EXTRA_WEATHER_GZ);
                byte[] compressed = bundle.getByteArray(EXTRA_WEATHER_GZ);
                String json = WeatherPayloadLimits.gunzip(compressed);

                final JSONArray weather = new JSONArray(json);
                requireLocationCount(weather.length());
                primaryJson = weather.getJSONObject(0);
                for (int i = 0; i < weather.length(); i++) {
                    weathers.add(weatherFromJson(weather.getJSONObject(i), receivedAt));
                }
            } else {
                LOG.debug("use extra {}", EXTRA_WEATHER_JSON);
                if (!bundle.containsKey(EXTRA_WEATHER_JSON)) {
                    LOG.warn("Bundle key {} not found", EXTRA_WEATHER_JSON);
                    return;
                }

                final String primary = Objects.requireNonNull(bundle.getString(EXTRA_WEATHER_JSON));
                WeatherPayloadLimits.checkJsonEnvelope(primary);
                final JSONObject primaryWeatherJson = new JSONObject(primary);
                primaryJson = primaryWeatherJson;
                final WeatherSpec primaryWeather = weatherFromJson(primaryWeatherJson, receivedAt);

                weathers.add(primaryWeather);

                if (bundle.containsKey(EXTRA_WEATHER_SECONDARY_JSON)) {
                    final String secondary = Objects.requireNonNull(bundle.getString(EXTRA_WEATHER_SECONDARY_JSON));
                    WeatherPayloadLimits.checkJsonEnvelope(secondary);
                    if (primary.length() + secondary.length() > WeatherPayloadLimits.MAX_EXPANDED) throw new JSONException("Weather JSON size limit exceeded");
                    final JSONArray secondaryWeatherJson = new JSONArray(secondary);
                    requireLocationCount(1 + secondaryWeatherJson.length());

                    for (int i = 0; i < secondaryWeatherJson.length(); i++) {
                        weathers.add(weatherFromJson(secondaryWeatherJson.getJSONObject(i), receivedAt));
                    }
                }
            }

            requireLocationCount(weathers.size());
            LOG.info("Got generic weather for {} locations", weathers.size());

            // try to avoid TransactionTooLargeException in DeviceService
            bundle.clear();
            intent.replaceExtras((Bundle)null);

            // Keep optional field presence from the original, already-validated primary object.
            // WeatherSpec uses zero defaults for missing wind/rain; those must not become real readings.
            final DashboardWeatherInput dashboard = BuildConfig.PRIVATE_STILL && primaryJson != null
                    ? DashboardWeatherInputJson.fromPrimary(primaryJson, weathers.get(0).getTimestamp(), ZoneId.systemDefault()) : null;
            if (!repository.setGenericWeatherSpecIfFresh(weathers, receivedAt, dashboard)) {
                repository.reportGenericWeather(GenericWeatherStatus.STALE);
                LOG.debug("Ignored stale or out-of-order generic weather update");
                return;
            }
            repository.reportGenericWeather(GenericWeatherStatus.ACCEPTED);
        } catch (final Exception e) {
            // Untrusted payloads may contain locations or other private text. Do not log them.
            LOG.warn("Rejected malformed or oversized generic weather payload");
            repository.reportGenericWeather(GenericWeatherStatus.REJECTED);
            return;
        }

        // #6186 - Avoid starting the DeviceCommunicationService if it is not yet running.
        if (DeviceCommunicationService.isRunning(context)) {
            GBApplication.deviceService().onSendWeather();
        }
    }

    private static void requireLocationCount(int count) throws JSONException {
        if (count < 1 || count > WeatherPayloadLimits.MAX_LOCATIONS) throw new JSONException("Invalid weather location count");
    }

    private WeatherSpec weatherFromJson(final JSONObject weatherJson, final long receivedAt) throws JSONException, java.io.IOException {
        final WeatherSpec weatherSpec = new WeatherSpec();
        if (weatherJson.optString("location", "").length() > 512 || weatherJson.optString("currentCondition", "").length() > 1024) throw new JSONException("Weather text limit exceeded");

        weatherSpec.setTimestamp(WeatherPayloadValidation.observationTime(weatherJson.opt("timestamp"), weatherJson.has("timestamp"), receivedAt));
        weatherSpec.setLocation(safelyGet(weatherJson, String.class, "location", ""));
        weatherSpec.setCurrentTemp(WeatherPayloadValidation.currentTemperature(weatherJson.opt("currentTemp")));
        final int min = optionalTemperature(weatherJson, "todayMinTemp");
        final int max = optionalTemperature(weatherJson, "todayMaxTemp");
        // Breezy reports the night and day values in these fields. Either can be warmer.
        final boolean inverted = min != 0 && max != 0 && min > max;
        weatherSpec.setTodayMinTemp(inverted ? max : min);
        weatherSpec.setTodayMaxTemp(inverted ? min : max);
        if (inverted) {
            weatherJson.put("todayMinTemp", max);
            weatherJson.put("todayMaxTemp", min);
        }
        validateOptionalFields(weatherJson);
        weatherSpec.setCurrentCondition(safelyGet(weatherJson, String.class, "currentCondition", ""));
        weatherSpec.setCurrentConditionCode(getInt(weatherJson, "currentConditionCode", 0));
        weatherSpec.setCurrentHumidity(getInt(weatherJson, "currentHumidity", 0));
        weatherSpec.setWindSpeed(getFloat(weatherJson, "windSpeed", 0.0f));
        weatherSpec.setWindDirection(getInt(weatherJson, "windDirection", 0));
        weatherSpec.setUvIndex(getFloat(weatherJson, "uvIndex", 0.0f));
        weatherSpec.setPrecipProbability(getInt(weatherJson, "precipProbability", 0));
        weatherSpec.setDewPoint(getInt(weatherJson, "dewPoint", 0));
        weatherSpec.setPressure(getFloat(weatherJson, "pressure", 0.0f));
        weatherSpec.setCloudCover(getInt(weatherJson, "cloudCover", 0));
        weatherSpec.setVisibility(getFloat(weatherJson, "visibility", 0.0f));
        weatherSpec.setSunRise(getInt(weatherJson, "sunRise", 0));
        weatherSpec.setSunSet(getInt(weatherJson, "sunSet", 0));
        weatherSpec.setMoonRise(getInt(weatherJson, "moonRise", 0));
        weatherSpec.setMoonSet(getInt(weatherJson, "moonSet", 0));
        weatherSpec.setMoonPhase(getInt(weatherJson, "moonPhase", 0));
        weatherSpec.setLatitude(getFloat(weatherJson, "latitude", 0.0f));
        weatherSpec.setLongitude(getFloat(weatherJson, "longitude", 0.0f));
        weatherSpec.setFeelsLikeTemp(getInt(weatherJson, "feelsLikeTemp", 0));
        weatherSpec.setIsCurrentLocation(getInt(weatherJson, "isCurrentLocation", -1));

        if (!weatherJson.isNull("airQuality")) {
            weatherSpec.setAirQuality(toAirQuality(weatherJson.getJSONObject("airQuality")));
        }

        if (!weatherJson.isNull("forecasts")) {
            final JSONArray forecastArray = weatherJson.getJSONArray("forecasts");
            if (forecastArray.length() > WeatherPayloadLimits.MAX_DAYS) throw new JSONException("Daily forecast limit exceeded");
            weatherSpec.setForecasts(new ArrayList<>());

            for (int i = 0, l = forecastArray.length(); i < l; i++) {
                final JSONObject forecastJson = forecastArray.getJSONObject(i);
                final int dayMin = optionalTemperature(forecastJson, "minTemp");
                final int dayMax = optionalTemperature(forecastJson, "maxTemp");
                // The native daily list is positional. Keep its known prefix when a day is incomplete.
                if (dayMin == 0 || dayMax == 0) break;

                final WeatherSpec.Daily forecast = new WeatherSpec.Daily();

                forecast.setConditionCode(getInt(forecastJson, "conditionCode", 0));
                forecast.setHumidity(getInt(forecastJson, "humidity", 0));
                forecast.setMaxTemp(Math.max(dayMin, dayMax));
                forecast.setMinTemp(Math.min(dayMin, dayMax));
                validateOptionalFields(forecastJson);
                forecast.setWindSpeed(getFloat(forecastJson, "windSpeed", 0.0f));
                forecast.setWindDirection(getInt(forecastJson, "windDirection", 0));
                forecast.setUvIndex(getFloat(forecastJson, "uvIndex", 0.0f));
                forecast.setPrecipProbability(getInt(forecastJson, "precipProbability", 0));
                forecast.setSunRise(getInt(forecastJson, "sunRise", 0));
                forecast.setSunSet(getInt(forecastJson, "sunSet", 0));
                forecast.setMoonRise(getInt(forecastJson, "moonRise", 0));
                forecast.setMoonSet(getInt(forecastJson, "moonSet", 0));
                forecast.setMoonPhase(getInt(forecastJson, "moonPhase", 0));
                forecast.setPressure(getFloat(forecastJson, "pressure", 0.0f));
                forecast.setCloudCover(getInt(forecastJson, "cloudCover", 0));

                if (!forecastJson.isNull("airQuality")) {
                    forecast.setAirQuality(toAirQuality(forecastJson.getJSONObject("airQuality")));
                }

                weatherSpec.getForecasts().add(forecast);
            }
        }

        if (!weatherJson.isNull("hourly")) {
            final JSONArray forecastArray = weatherJson.getJSONArray("hourly");
            if (forecastArray.length() > WeatherPayloadLimits.MAX_HOURS) throw new JSONException("Hourly forecast limit exceeded");
            weatherSpec.setHourly(new ArrayList<>());
            int previousTimestamp = 0;

            for (int i = 0, l = forecastArray.length(); i < l; i++) {
                final JSONObject forecastJson = forecastArray.getJSONObject(i);

                final WeatherSpec.Hourly forecast = new WeatherSpec.Hourly();

                forecast.setTimestamp(WeatherPayloadValidation.forecastTimestamp(forecastJson.opt("timestamp")));
                if (forecast.getTimestamp() <= previousTimestamp) throw new JSONException("Hourly forecasts are not chronological");
                previousTimestamp = forecast.getTimestamp();
                validateOptionalFields(forecastJson);
                // Each hour carries a timestamp and can be omitted without shifting the rest.
                final int temp = optionalTemperature(forecastJson, "temp");
                if (temp == 0) continue;
                forecast.setTemp(temp);
                forecast.setConditionCode(getInt(forecastJson, "conditionCode", 0));
                forecast.setHumidity(getInt(forecastJson, "humidity", 0));
                forecast.setWindSpeed(getFloat(forecastJson, "windSpeed", 0.0f));
                forecast.setWindDirection(getInt(forecastJson, "windDirection", 0));
                forecast.setUvIndex(getFloat(forecastJson, "uvIndex", 0.0f));
                forecast.setPrecipProbability(getInt(forecastJson, "precipProbability", 0));
                forecast.setDewPoint(getInt(forecastJson, "dewPoint", 0));
                forecast.setPressure(getFloat(forecastJson, "pressure", 0.0f));
                forecast.setCloudCover(getInt(forecastJson, "cloudCover", 0));

                weatherSpec.getHourly().add(forecast);
            }
        }

        return weatherSpec;
    }

    /** Optional absent fields keep upstream defaults; supplied fields must be numeric and sane.
     * Preserve the conventional -1 unknown sentinel for percentage and AQ fields. */
    private static void validateOptionalFields(final JSONObject json) throws java.io.IOException {
        for (String key : new String[]{"humidity", "currentHumidity", "precipProbability", "cloudCover"})
            optionalNumber(json, key, -1, 100, true);
        optionalNumber(json, "windDirection", -1, 360, true);
        optionalNumber(json, "windSpeed", -1, 500, false);
        optionalNumber(json, "uvIndex", -1, 50, false);
        optionalNumber(json, "pressure", -1, 1200, false);
        optionalNumber(json, "visibility", -1, 1_000_000, false);
        optionalNumber(json, "latitude", -90, 90, false);
        optionalNumber(json, "longitude", -180, 180, false);
        optionalNumber(json, "moonPhase", -1, 360, true);
        optionalNumber(json, "isCurrentLocation", -1, 1, true);
        for (String key : new String[]{"conditionCode", "currentConditionCode"}) optionalNumber(json, key, -1, 10_000, true);
        for (String key : new String[]{"sunRise", "sunSet", "moonRise", "moonSet"}) optionalNumber(json, key, 0, Integer.MAX_VALUE, true);
        for (String key : new String[]{"dewPoint", "feelsLikeTemp"})
            optionalTemperature(json, key);
    }
    private static int optionalTemperature(JSONObject json, String key) throws java.io.IOException {
        return WeatherPayloadValidation.optionalTemperature(json.opt(key), !json.isNull(key));
    }
    private static void optionalNumber(JSONObject json, String key, double low, double high, boolean integral) throws java.io.IOException {
        if (!json.isNull(key)) WeatherPayloadValidation.boundedNumber(json.opt(key), low, high, integral);
    }
    private WeatherSpec.AirQuality toAirQuality(final JSONObject jsonObject) throws java.io.IOException {
        for (String key : new String[]{"aqi", "coAqi", "no2Aqi", "o3Aqi", "pm10Aqi", "pm25Aqi", "so2Aqi"}) optionalNumber(jsonObject, key, -1, Integer.MAX_VALUE, true);
        for (String key : new String[]{"co", "no2", "o3", "pm10", "pm25", "so2"}) optionalNumber(jsonObject, key, -1, 1_000_000, false);
        final WeatherSpec.AirQuality airQuality = new WeatherSpec.AirQuality();
        airQuality.setAqi(getInt(jsonObject, "aqi", -1));
        airQuality.setCo(getFloat(jsonObject, "co", -1.0f));
        airQuality.setNo2(getFloat(jsonObject, "no2", -1.0f));
        airQuality.setO3(getFloat(jsonObject, "o3", -1.0f));
        airQuality.setPm10(getFloat(jsonObject, "pm10", -1.0f));
        airQuality.setPm25(getFloat(jsonObject, "pm25", -1.0f));
        airQuality.setSo2(getFloat(jsonObject, "so2", -1.0f));
        airQuality.setCoAqi(getInt(jsonObject, "coAqi", -1));
        airQuality.setNo2Aqi(getInt(jsonObject, "no2Aqi", -1));
        airQuality.setO3Aqi(getInt(jsonObject, "o3Aqi", -1));
        airQuality.setPm10Aqi(getInt(jsonObject, "pm10Aqi", -1));
        airQuality.setPm25Aqi(getInt(jsonObject, "pm25Aqi", -1));
        airQuality.setSo2Aqi(getInt(jsonObject, "so2Aqi", -1));

        return airQuality;
    }

    private <T> T safelyGet(JSONObject jsonObject, Class<T> tClass, String name, T defaultValue) {
        try {
            if (jsonObject.has(name)) {
                Object value = jsonObject.get(name);

                if (tClass.isInstance(value)) {
                    return (T) value;
                }
            }
        } catch (Exception e) {
            //
        }
        return defaultValue;
    }

    /**
     * Returns the number mapped by {@code name} as a float, or {@code defaultValue} if no such mapping
     * exists.
     */
    private static float getFloat(@NonNull final JSONObject jsonObject, @NonNull final String name, final float defaultValue) {
        try {
            final Object raw = jsonObject.opt(name);
            if (raw instanceof final Number value) {
                return value.floatValue();
            }
        } catch (final Exception ignored) {
            //
        }
        return defaultValue;
    }

    /**
     * Returns the number mapped by {@code name} as an integer, or {@code defaultValue} if no such mapping
     * exists.
     */
    private static int getInt(@NonNull final JSONObject jsonObject, @NonNull final String name, final int defaultValue) {
        try {
            final Object raw = jsonObject.opt(name);
            if (raw instanceof final Number value) {
                return value.intValue();
            }
        } catch (final Exception ignored) {
            //
        }
        return defaultValue;
    }
}
