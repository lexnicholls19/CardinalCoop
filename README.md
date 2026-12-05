# CardinalCoop 📍

**CardinalCoop** is an advanced Android application designed to calculate the optimal meeting location for multiple origins (participants) using a **Multi-Source Dijkstra Algorithm** operating over real-world road network graphs extracted dynamically from OpenStreetMap.

Whether organizing a team gathering, a group study session, or a social meetup, CardinalCoop finds the central meeting point that minimizes total travel distance or balances travel equity among all participants.

---

## 🌟 Key Features

- 🎯 **Multi-Origin Selection**: Dynamically add, edit, or remove multiple origin points ($A, B, C, \dots$) with real-time UI updates and neon color coding.
- 🔍 **Real-Time Geocoding**: Search for addresses or place names using OpenStreetMap's Nominatim API with debounced search suggestions.
- 🌐 **Dynamic Road Network Fetching**: Queries OpenStreetMap's Overpass API to construct a localized, real-world road network graph with robust multi-mirror server failover.
- ⚡ **Multi-Source Dijkstra Engine**: Solves for the optimal graph vertex with step-by-step 60 FPS visual frontier expansion.
- ⚖️ **Dual Optimization Criteria**:
  - **Minimum Total Distance (`MIN_SUM_DISTANCE`)**: Minimizes the cumulative distance traveled across all participants.
  - **Equitable / Minimax Distance (`MINIMAX_DISTANCE`)**: Minimizes the maximum distance traveled by any single participant to ensure fairness.
- 🎨 **Cyberpunk Dark Theme & Custom Map**: Stylish dark-mode Google Map styling with glowing polyline routes and custom vector markers.
- ⚙️ **Interactive Speed & Algorithm Controls**: Adjust search expansion animation speed in real time (1x to 10x) via a dedicated bottom sheet.

---

## 🛠️ Tech Stack & Architecture

- **Language**: Kotlin 1.9 / 2.0
- **UI Framework**: Jetpack Compose (BOM `2024.10.01`), Material 3
- **Architecture**: MVVM with Kotlin Coroutines, StateFlow, and Flow streams
- **Map & Location**: Google Maps SDK for Android (`maps-compose` 4.3.3, `play-services-maps` 19.0.0)
- **Networking**: Retrofit 2, OkHttp 4 (with logging interceptor), Gson
- **External Data & Services**:
  - **Nominatim API**: Geocoding and address search
  - **Overpass API**: OpenStreetMap road network geometry & topology parsing

---

## 🚀 Local Setup & Configuration

Follow these steps to set up and run the project locally:

### 1. Prerequisites
- Android Studio Ladybug or newer
- JDK 11 (or higher)
- Android SDK (API Level 26+)
- A Google Maps API Key ([Get a key here](https://developers.google.com/maps/documentation/android-sdk/get-api-key))

### 2. Clone the Repository
```bash
git clone https://github.com/your-username/CardinalCoop.git
cd CardinalCoop
```

### 3. Configure `local.properties`
Copy `local.properties.example` to `local.properties` in the project root:

```bash
cp local.properties.example local.properties
```

Open `local.properties` and add your Google Maps API Key:

```properties
sdk.dir=/path/to/your/Android/Sdk
MAPS_API_KEY=your_actual_google_maps_api_key_here
```

> **Note**: `local.properties` is listed in `.gitignore` to prevent committing API keys to version control.

### 4. Build and Run
1. Open the project in **Android Studio**.
2. Perform a **Gradle Sync**.
3. Select an Android emulator or connected device (Android 8.0 / API 26+).
4. Click **Run** (`Shift + F10`).

---

## 🗺️ Project Roadmap

- 🧹 **Package Consolidation**: Unify and clean up package references under `com.lexnicholls.cardinalcoop`.
- 📍 **My Current Location & Runtime Permissions**: Implement explicit location permission handling to instantly add the device's live GPS coordinates as an origin point.
- 💾 **Road Graph Caching**: Implement in-memory and disk caching (Room / SQLite) for downloaded Overpass network graphs to accelerate re-calculations.
- 🧭 **Navigation Bottom Sheet**: Add turn-by-turn route breakdown and step-by-step driving directions from each origin to the meeting point.

---

## 📄 License

This project is open source and available under the [MIT License](LICENSE).
