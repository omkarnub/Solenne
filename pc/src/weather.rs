use serde::{Deserialize, Serialize};
use std::io::Read;
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

const MAX_WEATHER_JSON_BYTES: usize = 1024 * 1024; // 1 MiB
static CACHED_IP_COORDS: OnceLock<Mutex<Option<(String, f64, f64)>>> = OnceLock::new();

pub fn clear_cached_ip_coords() {
    if let Ok(mut g) = CACHED_IP_COORDS.get_or_init(|| Mutex::new(None)).lock() {
        *g = None;
    }
}

fn weather_agent(timeout_secs: u64) -> ureq::Agent {
    ureq::AgentBuilder::new()
        .https_only(true)
        .timeout_connect(Duration::from_secs(timeout_secs))
        .timeout(Duration::from_secs(timeout_secs))
        .build()
}

fn fetch_json_bounded(url: &str, timeout_secs: u64) -> Result<serde_json::Value, String> {
    let resp = weather_agent(timeout_secs)
        .get(url)
        .call()
        .map_err(|e| format!("Request failed: {e}"))?;
    let mut buf = Vec::new();
    resp.into_reader()
        .take((MAX_WEATHER_JSON_BYTES + 1) as u64)
        .read_to_end(&mut buf)
        .map_err(|e| format!("Read failed: {e}"))?;
    if buf.len() > MAX_WEATHER_JSON_BYTES {
        return Err("Weather response exceeded size limit".into());
    }
    serde_json::from_slice(&buf).map_err(|e| format!("Invalid JSON: {e}"))
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Default)]
pub struct HourlyForecastItem {
    pub hour: u8,
    pub temp_c: f64,
    pub weather_code: i64,
    pub precip_prob: u8,
    pub is_day: bool,
}

#[derive(Debug, Clone, Serialize, Default)]
pub struct WeatherData {
    pub city: String,
    pub temp_c: f64,
    pub feels_like_c: f64,
    pub high_c: f64,
    pub low_c: f64,
    pub humidity_pct: u8,
    pub wind_kmh: f64,
    pub weather_code: i64,
    pub precip_prob_pct: u8,
    pub uv_index: f64,
    pub sunrise: String,
    pub sunset: String,
    pub condition: String,
    pub is_day: bool,
    pub hourly: Vec<HourlyForecastItem>,
    pub updated_at_ms: i64,
    pub error: Option<String>,
}

fn now_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

pub fn wmo_code_to_label(code: i64) -> &'static str {
    match code {
        0 => "Clear Sky",
        1 => "Mainly Clear",
        2 => "Partly Cloudy",
        3 => "Overcast",
        45 | 48 => "Foggy",
        51 | 53 | 55 => "Drizzle",
        56 | 57 => "Freezing Drizzle",
        61 | 63 | 65 => "Rain",
        66 | 67 => "Freezing Rain",
        71 | 73 | 75 | 77 => "Snow",
        80..=82 => "Rain Showers",
        85 | 86 => "Snow Showers",
        95 => "Thunderstorm",
        96 | 99 => "Thunderstorm & Hail",
        _ => "Cloudy",
    }
}

fn url_encode_simple(s: &str) -> String {
    let mut out = String::with_capacity(s.len() * 2);
    for b in s.bytes() {
        if b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_' | b'.' | b'~') {
            out.push(b as char);
        } else if b == b' ' {
            out.push_str("%20");
        } else {
            out.push_str(&format!("%{:02X}", b));
        }
    }
    out
}

fn strip_iso_time(iso: &str) -> String {
    iso.split('T')
        .nth(1)
        .map(|t| t.chars().take(5).collect())
        .unwrap_or_default()
}

fn parse_iso_hour(iso: &str) -> u8 {
    iso.split('T')
        .nth(1)
        .and_then(|t| t.get(0..2))
        .and_then(|hh| hh.parse::<u8>().ok())
        .unwrap_or(0)
}

fn resolve_coords(city_query: &str, allow_ip_geo: bool) -> Result<(String, f64, f64), String> {
    let clean = city_query.trim();
    if !clean.is_empty() {
        let url = format!(
            "https://geocoding-api.open-meteo.com/v1/search?name={}&count=1&language=en&format=json",
            url_encode_simple(clean)
        );
        let resp = fetch_json_bounded(&url, 7).map_err(|e| format!("City lookup failed: {e}"))?;

        let first = resp
            .get("results")
            .and_then(|r| r.as_array())
            .and_then(|a| a.first())
            .ok_or_else(|| format!("City '{clean}' not found"))?;

        let name = first.get("name").and_then(|v| v.as_str()).unwrap_or(clean);
        let country = first.get("country").and_then(|v| v.as_str()).unwrap_or("");
        let label = if country.is_empty() {
            name.to_string()
        } else {
            format!("{name}, {country}")
        };
        let lat = first.get("latitude").and_then(|v| v.as_f64()).ok_or("Missing lat")?;
        let lon = first.get("longitude").and_then(|v| v.as_f64()).ok_or("Missing lon")?;
        return Ok((label, lat, lon));
    }

    if !allow_ip_geo {
        return Err("Set a city name or enable auto-location to fetch weather".into());
    }

    if let Ok(guard) = CACHED_IP_COORDS.get_or_init(|| Mutex::new(None)).lock() {
        if let Some(cached) = guard.as_ref() {
            return Ok(cached.clone());
        }
    }

    // Auto-detect city via ipwho.is (only when user opted into weather_auto_location)
    if let Ok(v) = fetch_json_bounded("https://ipwho.is/", 6) {
        if v.get("success").and_then(|b| b.as_bool()).unwrap_or(false) {
            if let (Some(lat), Some(lon)) = (
                v.get("latitude").and_then(|x| x.as_f64()),
                v.get("longitude").and_then(|x| x.as_f64()),
            ) {
                let city = v.get("city").and_then(|s| s.as_str()).unwrap_or("Local");
                let region = v.get("region").and_then(|s| s.as_str()).unwrap_or("");
                let label = if region.is_empty() {
                    city.to_string()
                } else {
                    format!("{city}, {region}")
                };
                if let Ok(mut g) = CACHED_IP_COORDS.get_or_init(|| Mutex::new(None)).lock() {
                    *g = Some((label.clone(), lat, lon));
                }
                return Ok((label, lat, lon));
            }
        }
    }

    // Secondary IP auto-detect fallback via ipapi.co
    if let Ok(v) = fetch_json_bounded("https://ipapi.co/json/", 6) {
        if let (Some(lat), Some(lon)) = (
            v.get("latitude").and_then(|x| x.as_f64()),
            v.get("longitude").and_then(|x| x.as_f64()),
        ) {
            let city = v.get("city").and_then(|s| s.as_str()).unwrap_or("Local");
            let region = v.get("region").and_then(|s| s.as_str()).unwrap_or("");
            let label = if region.is_empty() {
                city.to_string()
            } else {
                format!("{city}, {region}")
            };
            if let Ok(mut g) = CACHED_IP_COORDS.get_or_init(|| Mutex::new(None)).lock() {
                *g = Some((label.clone(), lat, lon));
            }
            return Ok((label, lat, lon));
        }
    }

    Err("Set a city name to fetch weather".into())
}

pub fn fetch_weather(city_query: &str, allow_ip_geo: bool) -> WeatherData {
    let (city, lat, lon) = match resolve_coords(city_query, allow_ip_geo) {
        Ok(res) => res,
        Err(err) => {
            return WeatherData {
                city: city_query.trim().to_string(),
                error: Some(err),
                ..Default::default()
            };
        }
    };

    let url = format!(
        "https://api.open-meteo.com/v1/forecast?latitude={lat:.4}&longitude={lon:.4}&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,wind_speed_10m&hourly=temperature_2m,weather_code,precipitation_probability,is_day&daily=temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max,precipitation_probability_max&timezone=auto&forecast_days=2"
    );

    let json = match fetch_json_bounded(&url, 8) {
        Ok(v) => v,
        Err(e) => {
            return WeatherData {
                city,
                error: Some(format!("Weather fetch failed: {e}")),
                ..Default::default()
            };
        }
    };

    let cur = json.get("current");
    let daily = json.get("daily");
    let hourly_obj = json.get("hourly");

    let cur_time_iso = cur
        .and_then(|c| c.get("time"))
        .and_then(|v| v.as_str())
        .unwrap_or("");

    let temp_c = cur
        .and_then(|c| c.get("temperature_2m"))
        .and_then(|v| v.as_f64())
        .unwrap_or(0.0);
    let feels_like_c = cur
        .and_then(|c| c.get("apparent_temperature"))
        .and_then(|v| v.as_f64())
        .unwrap_or(temp_c);
    let humidity_pct = cur
        .and_then(|c| c.get("relative_humidity_2m"))
        .and_then(|v| v.as_u64())
        .unwrap_or(0)
        .min(100) as u8;
    let wind_kmh = cur
        .and_then(|c| c.get("wind_speed_10m"))
        .and_then(|v| v.as_f64())
        .unwrap_or(0.0);
    let is_day = cur
        .and_then(|c| c.get("is_day"))
        .and_then(|v| v.as_i64())
        .unwrap_or(1)
        != 0;
    let code = cur
        .and_then(|c| c.get("weather_code"))
        .and_then(|v| v.as_i64())
        .unwrap_or(0);

    let high_c = daily
        .and_then(|d| d.get("temperature_2m_max"))
        .and_then(|a| a.as_array())
        .and_then(|a| a.first())
        .and_then(|v| v.as_f64())
        .unwrap_or(temp_c);
    let low_c = daily
        .and_then(|d| d.get("temperature_2m_min"))
        .and_then(|a| a.as_array())
        .and_then(|a| a.first())
        .and_then(|v| v.as_f64())
        .unwrap_or(temp_c);
    let sunrise = daily
        .and_then(|d| d.get("sunrise"))
        .and_then(|a| a.as_array())
        .and_then(|a| a.first())
        .and_then(|v| v.as_str())
        .map(strip_iso_time)
        .unwrap_or_default();
    let sunset = daily
        .and_then(|d| d.get("sunset"))
        .and_then(|a| a.as_array())
        .and_then(|a| a.first())
        .and_then(|v| v.as_str())
        .map(strip_iso_time)
        .unwrap_or_default();
    let uv_index = daily
        .and_then(|d| d.get("uv_index_max"))
        .and_then(|a| a.as_array())
        .and_then(|a| a.first())
        .and_then(|v| v.as_f64())
        .unwrap_or(0.0);
    let daily_precip = daily
        .and_then(|d| d.get("precipitation_probability_max"))
        .and_then(|a| a.as_array())
        .and_then(|a| a.first())
        .and_then(|v| v.as_u64())
        .unwrap_or(0)
        .min(100) as u8;

    let mut hourly = Vec::new();
    let mut cur_precip = daily_precip;
    if let Some(h) = hourly_obj {
        let times = h.get("time").and_then(|v| v.as_array());
        let temps = h.get("temperature_2m").and_then(|v| v.as_array());
        let codes = h.get("weather_code").and_then(|v| v.as_array());
        let precips = h.get("precipitation_probability").and_then(|v| v.as_array());
        let days = h.get("is_day").and_then(|v| v.as_array());
        if let (Some(times), Some(temps)) = (times, temps) {
            let cur_hour_prefix: String = cur_time_iso.chars().take(13).collect();
            let start_idx = if cur_hour_prefix.len() == 13 {
                times
                    .iter()
                    .position(|t| {
                        t.as_str()
                            .and_then(|s| s.get(0..13))
                            .is_some_and(|p| p > cur_hour_prefix.as_str())
                    })
                    .unwrap_or(0)
            } else {
                0
            };

            if start_idx > 0 {
                if let Some(p) = precips
                    .and_then(|a| a.get(start_idx - 1))
                    .and_then(|v| v.as_u64())
                {
                    cur_precip = p.min(100) as u8;
                }
            }

            for idx in start_idx..(start_idx + 6).min(times.len()).min(temps.len()) {
                let iso = times[idx].as_str().unwrap_or("");
                let t_c = temps[idx].as_f64().unwrap_or(temp_c);
                let w_code = codes
                    .and_then(|a| a.get(idx))
                    .and_then(|v| v.as_i64())
                    .unwrap_or(code);
                let p_prob = precips
                    .and_then(|a| a.get(idx))
                    .and_then(|v| v.as_u64())
                    .unwrap_or(0)
                    .min(100) as u8;
                let day_flag = days
                    .and_then(|a| a.get(idx))
                    .and_then(|v| v.as_i64())
                    .unwrap_or(if is_day { 1 } else { 0 })
                    != 0;
                hourly.push(HourlyForecastItem {
                    hour: parse_iso_hour(iso),
                    temp_c: t_c,
                    weather_code: w_code,
                    precip_prob: p_prob,
                    is_day: day_flag,
                });
            }
        }
    }

    WeatherData {
        city,
        temp_c,
        feels_like_c,
        high_c,
        low_c,
        humidity_pct,
        wind_kmh,
        weather_code: code,
        precip_prob_pct: cur_precip,
        uv_index,
        sunrise,
        sunset,
        condition: wmo_code_to_label(code).to_string(),
        is_day,
        hourly,
        updated_at_ms: now_ms(),
        error: None,
    }
}
