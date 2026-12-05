package com.example.cardinalcoop.ui.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.location.LocationManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cardinalcoop.data.model.NominatimPlace
import com.example.cardinalcoop.domain.model.MeetingPointResult
import com.example.cardinalcoop.domain.model.OptimizationCriterion
import com.example.cardinalcoop.domain.model.SearchStatus
import com.example.cardinalcoop.ui.theme.CyberBgDark
import com.example.cardinalcoop.ui.theme.CyberPrimary
import com.example.cardinalcoop.ui.theme.CyberSecondary
import com.example.cardinalcoop.ui.theme.CyberSurfaceDark
import com.example.cardinalcoop.ui.theme.CyberSurfaceVariant
import com.example.cardinalcoop.ui.theme.CyberTextPrimary
import com.example.cardinalcoop.ui.theme.CyberTextSecondary
import com.example.cardinalcoop.ui.theme.OriginNeonColors
import com.example.cardinalcoop.ui.viewmodel.MeetingPointViewModel
import com.example.cardinalcoop.ui.viewmodel.NamedOrigin
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeetingPointMapScreen(
    viewModel: MeetingPointViewModel
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // Default map position: Bogotá / Mosquera (4.6533, -74.0836)
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(LatLng(4.6533, -74.0836), 13f)
    }

    val mapProperties = remember {
        MapProperties(
            mapStyleOptions = try {
                MapStyleOptions(MapStyle.DARK_MAP_STYLE)
            } catch (_: Exception) {
                null
            }
        )
    }

    var showSettingsSheet by remember { mutableStateOf(false) }

    fun centerOnDeviceLocation() {
        try {
            val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            val hasGps = locationManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true
            val hasNetwork = locationManager?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true

            var lastKnownLocation: android.location.Location? = null
            if (locationManager != null) {
                if (hasGps) {
                    lastKnownLocation = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                }
                if (lastKnownLocation == null && hasNetwork) {
                    lastKnownLocation = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                }
            }

            val targetLatLng = if (lastKnownLocation != null) {
                LatLng(lastKnownLocation.latitude, lastKnownLocation.longitude)
            } else {
                LatLng(4.6533, -74.0836) // Fallback: Bogotá/Mosquera
            }

            coroutineScope.launch {
                cameraPositionState.animate(
                    CameraUpdateFactory.newLatLngZoom(targetLatLng, 15f)
                )
            }
        } catch (_: SecurityException) {
            coroutineScope.launch {
                cameraPositionState.animate(
                    CameraUpdateFactory.newLatLngZoom(LatLng(4.6533, -74.0836), 14f)
                )
            }
        }
    }

    // Auto fit camera whenever user origins list changes or search result is found
    LaunchedEffect(uiState.userOrigins) {
        if (uiState.userOrigins.isNotEmpty()) {
            val builder = LatLngBounds.builder()
            uiState.userOrigins.forEach { builder.include(it.latLng) }
            (uiState.searchStatus as? SearchStatus.Found)?.result?.meetingLatLng?.let {
                builder.include(it)
            }
            try {
                if (uiState.userOrigins.size == 1) {
                    cameraPositionState.animate(
                        CameraUpdateFactory.newLatLngZoom(uiState.userOrigins.first().latLng, 14f)
                    )
                } else {
                    cameraPositionState.animate(
                        CameraUpdateFactory.newLatLngBounds(builder.build(), 120)
                    )
                }
            } catch (_: Exception) {
                // If bounds are equal or map not laid out yet
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // --- GOOGLE MAP ---
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = cameraPositionState,
            properties = mapProperties,
            uiSettings = MapUiSettings(
                zoomControlsEnabled = false,
                myLocationButtonEnabled = false
            ),
            onMapClick = { } // Map click point addition disabled
        ) {
            // 1. Draw Explored Edges per Origin (Dijkstra Expansion Fronts with Cyberpunk Glow)
            val stepState = uiState.stepState
            stepState.exploredEdgesPerOrigin.forEach { (originIdx, segments) ->
                val baseColorHex = OriginNeonColors[originIdx % OriginNeonColors.size]
                val composeColor = Color(baseColorHex)

                segments.forEach { (start, end) ->
                    Polyline(
                        points = listOf(start, end),
                        color = composeColor.copy(alpha = 0.35f),
                        width = 10f
                    )
                    Polyline(
                        points = listOf(start, end),
                        color = composeColor,
                        width = 4f
                    )
                }
            }

            // 2. Draw Final Optimal Routes (when found)
            (uiState.searchStatus as? SearchStatus.Found)?.result?.let { result ->
                result.optimalRoutes.forEach { (originIdx, routePath) ->
                    if (routePath.size >= 2) {
                        val baseColorHex = OriginNeonColors[originIdx % OriginNeonColors.size]
                        val composeColor = Color(baseColorHex)

                        Polyline(
                            points = routePath,
                            color = composeColor.copy(alpha = 0.4f),
                            width = 16f
                        )
                        Polyline(
                            points = routePath,
                            color = Color(0xFF00FF66), // Bright Neon Green center route line
                            width = 7f
                        )
                    }
                }

                // Optimal Meeting Point Marker
                Marker(
                    state = MarkerState(position = result.meetingLatLng),
                    title = "¡Punto de Encuentro Central!",
                    snippet = "Distancia total: ${formatDistance(result.totalDistanceMeters)}",
                    icon = createCentralMeetingMarkerIcon()
                )
            }

            // 3. Current Dijkstra Search Front Candidate Marker
            stepState.currentCandidateLatLng?.let { candidate ->
                if (uiState.searchStatus is SearchStatus.Simulating) {
                    Marker(
                        state = MarkerState(position = candidate),
                        title = "Explorando...",
                        icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_CYAN)
                    )
                }
            }

            // 4. Draw User Origin Markers (A, B, C...)
            uiState.userOrigins.forEachIndexed { index, namedOrigin ->
                val colorHex = OriginNeonColors[index % OriginNeonColors.size]
                val label = getOriginLabel(index)
                Marker(
                    state = MarkerState(position = namedOrigin.latLng),
                    title = "Punto $label: ${namedOrigin.name}",
                    snippet = "Toca para opciones",
                    icon = createNeonOriginMarkerIcon(label, colorHex)
                )
            }
        }

        // --- TOP SEARCH BAR & AUTOCOMPLETE SECTION ---
        TopSearchBarSection(
            userOrigins = uiState.userOrigins,
            searchQuery = uiState.searchQuery,
            searchResults = uiState.searchResults,
            isSearching = uiState.isSearching,
            activeRowIndex = uiState.activeRowIndex,
            onQueryChanged = { query, rowIdx -> viewModel.onSearchQueryChanged(query, rowIdx) },
            onPerformSearch = { q -> viewModel.performSearch(q) },
            onSuggestionSelected = { place -> viewModel.selectSuggestion(place) },
            onClearQuery = { viewModel.clearSearchQuery() },
            onRemoveOrigin = { idx -> viewModel.removeOrigin(idx) },
            onClearAll = { viewModel.clearOrigins() },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 40.dp, start = 16.dp, end = 16.dp)
        )

        // --- ERROR BANNER ---
        uiState.errorMessage?.let { errorText ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 220.dp, start = 16.dp, end = 16.dp)
                    .fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = errorText,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f),
                        fontSize = 13.sp
                    )
                    IconButton(onClick = { viewModel.dismissError() }) {
                        Icon(Icons.Default.Clear, contentDescription = "Cerrar")
                    }
                }
            }
        }

        // --- FLOATING ACTION CONTROLS & FABs ---
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 24.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.End
        ) {
            // My Location FAB (ABOVE Settings FAB)
            FloatingActionButton(
                onClick = { centerOnDeviceLocation() },
                containerColor = CyberSurfaceVariant,
                contentColor = CyberPrimary
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = "Centrar en mi ubicación")
            }

            // Speed / Settings FAB
            FloatingActionButton(
                onClick = { showSettingsSheet = true },
                containerColor = CyberSurfaceVariant,
                contentColor = CyberPrimary
            ) {
                Icon(Icons.Default.Settings, contentDescription = "Ajustes de Algoritmo")
            }

            // Clear Origins FAB
            if (uiState.userOrigins.isNotEmpty()) {
                FloatingActionButton(
                    onClick = { viewModel.clearOrigins() },
                    containerColor = CyberSurfaceVariant,
                    contentColor = CyberSecondary
                ) {
                    Icon(Icons.Default.Clear, contentDescription = "Limpiar Puntos")
                }
            }

            // Start Dijkstra Search FAB (Requires >= 2 points)
            FloatingActionButton(
                onClick = { viewModel.startMeetingSearch() },
                containerColor = if (uiState.userOrigins.size >= 2) CyberPrimary else CyberSurfaceVariant,
                contentColor = if (uiState.userOrigins.size >= 2) CyberBgDark else CyberTextSecondary
            ) {
                if (uiState.searchStatus is SearchStatus.LoadingGraph ||
                    uiState.searchStatus is SearchStatus.Simulating
                ) {
                    CircularProgressIndicator(
                        color = CyberBgDark,
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.5.dp
                    )
                } else {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Buscar Punto de Encuentro")
                }
            }
        }

        // --- RESULTS BOTTOM CARD ---
        (uiState.searchStatus as? SearchStatus.Found)?.result?.let { result ->
            ResultsBottomCard(
                result = result,
                userOriginsCount = uiState.userOrigins.size,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp, bottom = 24.dp, end = 90.dp)
            )
        }
    }

    // --- MODAL BOTTOM SHEET FOR CRITERIA & SPEED CONTROL ---
    if (showSettingsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSettingsSheet = false },
            sheetState = rememberModalBottomSheetState(),
            containerColor = CyberSurfaceDark
        ) {
            SettingsSheetContent(
                criterion = uiState.criterion,
                speedMultiplier = uiState.speedMultiplier,
                onCriterionSelected = { newCriterion ->
                    viewModel.setOptimizationCriterion(newCriterion)
                },
                onSpeedChanged = { newSpeed ->
                    viewModel.setSpeedMultiplier(newSpeed)
                },
                onClose = { showSettingsSheet = false }
            )
        }
    }
}

@Composable
private fun TopSearchBarSection(
    userOrigins: List<NamedOrigin>,
    searchQuery: String,
    searchResults: List<NominatimPlace>,
    isSearching: Boolean,
    activeRowIndex: Int?,
    onQueryChanged: (String, Int?) -> Unit,
    onPerformSearch: (String?) -> Unit,
    onSuggestionSelected: (NominatimPlace) -> Unit,
    onClearQuery: () -> Unit,
    onRemoveOrigin: (Int) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (userOrigins.isEmpty()) {
            // --- 1. INITIAL PILL STATE (0 points added) ---
            ElevatedCard(
                colors = CardDefaults.elevatedCardColors(containerColor = CyberSurfaceDark),
                shape = CircleShape,
                elevation = CardDefaults.elevatedCardElevation(defaultElevation = 8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = null,
                        tint = CyberPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))

                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Buscar dirección o lugar...",
                                style = TextStyle(color = CyberTextSecondary, fontSize = 15.sp)
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { onQueryChanged(it, null) },
                            textStyle = TextStyle(color = CyberTextPrimary, fontSize = 15.sp),
                            cursorBrush = SolidColor(CyberPrimary),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onPerformSearch(null) }),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (isSearching) {
                        CircularProgressIndicator(
                            color = CyberPrimary,
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onPerformSearch(null) },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Default.Search, contentDescription = "Buscar", tint = CyberPrimary)
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        IconButton(
                            onClick = onClearQuery,
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Limpiar", tint = CyberTextSecondary)
                        }
                    }
                }
            }
        } else {
            // --- 2. EXPANDED MULTI-STOP CARD STATE (1 or more points added) ---
            ElevatedCard(
                colors = CardDefaults.elevatedCardColors(containerColor = CyberSurfaceDark.copy(alpha = 0.95f)),
                shape = RoundedCornerShape(18.dp),
                elevation = CardDefaults.elevatedCardElevation(defaultElevation = 10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Ubicaciones (${userOrigins.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyberPrimary,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        )
                        IconButton(
                            onClick = onClearAll,
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Limpiar todo", tint = CyberTextSecondary)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(userOrigins) { index, origin ->
                            val colorHex = OriginNeonColors[index % OriginNeonColors.size]
                            val label = getOriginLabel(index)
                            val isBeingEdited = activeRowIndex == index

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.width(32.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(Color(colorHex))
                                    ) {
                                        Text(
                                            text = label,
                                            color = Color.Black,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .width(2.dp)
                                            .height(16.dp)
                                            .background(Color(colorHex).copy(alpha = 0.4f))
                                    )
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(CyberSurfaceVariant.copy(alpha = 0.6f))
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    if (isBeingEdited) {
                                        BasicTextField(
                                            value = searchQuery,
                                            onValueChange = { onQueryChanged(it, index) },
                                            textStyle = TextStyle(color = CyberTextPrimary, fontSize = 14.sp),
                                            cursorBrush = SolidColor(CyberPrimary),
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                            keyboardActions = KeyboardActions(onSearch = { onPerformSearch(null) }),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    } else {
                                        Text(
                                            text = origin.name,
                                            style = TextStyle(color = CyberTextPrimary, fontSize = 14.sp),
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onQueryChanged(origin.name, index) }
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(6.dp))

                                IconButton(
                                    onClick = { onRemoveOrigin(index) },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Eliminar punto",
                                        tint = CyberTextSecondary
                                    )
                                }
                            }
                        }

                        // Active "+ Agregar otra ubicación..." row at end
                        item {
                            val nextIndex = userOrigins.size
                            val nextColorHex = OriginNeonColors[nextIndex % OriginNeonColors.size]
                            val nextLabel = getOriginLabel(nextIndex)
                            val isNewPointActive = activeRowIndex == null

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(Color(nextColorHex).copy(alpha = 0.5f))
                                ) {
                                    Text(
                                        text = nextLabel,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(1.dp, CyberPrimary.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                        .background(CyberSurfaceVariant)
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    val currentText = if (isNewPointActive) searchQuery else ""
                                    if (currentText.isEmpty()) {
                                        Text(
                                            text = "+ Agregar otra ubicación...",
                                            style = TextStyle(color = CyberTextSecondary, fontSize = 13.sp)
                                        )
                                    }
                                    BasicTextField(
                                        value = currentText,
                                        onValueChange = { onQueryChanged(it, null) },
                                        textStyle = TextStyle(color = CyberTextPrimary, fontSize = 14.sp),
                                        cursorBrush = SolidColor(CyberPrimary),
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = { onPerformSearch(null) }),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                if (isSearching && isNewPointActive) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    CircularProgressIndicator(
                                        color = CyberPrimary,
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else if (isNewPointActive && searchQuery.isNotEmpty()) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    IconButton(
                                        onClick = { onPerformSearch(null) },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(Icons.Default.Search, contentDescription = "Buscar", tint = CyberPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- 3. AUTOCOMPLETE SUGGESTIONS DROPDOWN MENU ---
        AnimatedVisibility(
            visible = searchResults.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = CyberSurfaceDark),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, CyberPrimary.copy(alpha = 0.5f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    searchResults.take(5).forEachIndexed { index, place ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSuggestionSelected(place) }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Place,
                                contentDescription = null,
                                tint = CyberPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = place.shortName,
                                    style = TextStyle(color = CyberTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                    maxLines = 1
                                )
                                if (place.secondaryName.isNotEmpty()) {
                                    Text(
                                        text = place.secondaryName,
                                        style = TextStyle(color = CyberTextSecondary, fontSize = 12.sp),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        if (index < searchResults.take(5).lastIndex) {
                            HorizontalDivider(color = CyberSurfaceVariant, thickness = 0.5.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultsBottomCard(
    result: MeetingPointResult,
    userOriginsCount: Int,
    modifier: Modifier = Modifier
) {
    ElevatedCard(
        colors = CardDefaults.elevatedCardColors(containerColor = CyberSurfaceDark.copy(alpha = 0.95f)),
        shape = RoundedCornerShape(20.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Resumen del Punto Central",
                    style = MaterialTheme.typography.titleMedium,
                    color = CyberTextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Icon(
                    imageVector = Icons.Default.DirectionsRun,
                    contentDescription = null,
                    tint = CyberPrimary
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Distancia Total", style = MaterialTheme.typography.bodySmall, color = CyberTextSecondary)
                    Text(formatDistance(result.totalDistanceMeters), style = MaterialTheme.typography.bodyLarge, color = CyberPrimary, fontWeight = FontWeight.Bold)
                }
                Column {
                    Text("Distancia Máx. (Equitativa)", style = MaterialTheme.typography.bodySmall, color = CyberTextSecondary)
                    Text(formatDistance(result.maxDistanceMeters), style = MaterialTheme.typography.bodyLarge, color = CyberSecondary, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text("Distancia individual desde cada origen:", style = MaterialTheme.typography.labelMedium, color = CyberTextSecondary)
            Spacer(modifier = Modifier.height(6.dp))

            LazyColumn(
                modifier = Modifier.height(100.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(result.individualDistancesMeters.toList()) { index, (originIdx, dist) ->
                    val colorHex = OriginNeonColors[originIdx % OriginNeonColors.size]
                    val label = getOriginLabel(originIdx)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(Color(colorHex))
                        ) {
                            Text(
                                text = label,
                                color = Color.Black,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Ubicación $label",
                            style = MaterialTheme.typography.bodySmall,
                            color = CyberTextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = formatDistance(dist),
                            style = MaterialTheme.typography.bodySmall,
                            color = CyberTextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSheetContent(
    criterion: OptimizationCriterion,
    speedMultiplier: Float,
    onCriterionSelected: (OptimizationCriterion) -> Unit,
    onSpeedChanged: (Float) -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp)
    ) {
        Text(
            text = "Configuración del Algoritmo",
            style = MaterialTheme.typography.titleLarge,
            color = CyberTextPrimary,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "Criterio de Optimización del Punto Central",
            style = MaterialTheme.typography.titleSmall,
            color = CyberPrimary
        )

        Spacer(modifier = Modifier.height(10.dp))

        OptimizationCriterion.values().forEach { item ->
            val selected = item == criterion
            Card(
                onClick = { onCriterionSelected(item) },
                colors = CardDefaults.cardColors(
                    containerColor = if (selected) CyberSurfaceVariant else CyberSurfaceDark
                ),
                border = if (selected) androidx.compose.foundation.BorderStroke(1.5.dp, CyberPrimary) else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (selected) CyberPrimary else CyberTextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = item.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = CyberTextSecondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Velocidad de Animación de Expansión (${speedMultiplier.toInt()}x)",
            style = MaterialTheme.typography.titleSmall,
            color = CyberPrimary
        )

        Slider(
            value = speedMultiplier,
            onValueChange = onSpeedChanged,
            valueRange = 1f..10f,
            steps = 8,
            colors = SliderDefaults.colors(
                thumbColor = CyberPrimary,
                activeTrackColor = CyberPrimary,
                inactiveTrackColor = CyberSurfaceVariant
            )
        )

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = onClose,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = CyberPrimary, contentColor = CyberBgDark)
        ) {
            Text("Aplicar y Cerrar", fontWeight = FontWeight.Bold)
        }
    }
}

private fun getOriginLabel(index: Int): String {
    return if (index < 26) {
        ('A' + index).toString()
    } else {
        "${index + 1}"
    }
}

private fun formatDistance(distMeters: Double): String {
    return if (distMeters >= 1000) {
        String.format("%.2f km", distMeters / 1000.0)
    } else {
        String.format("%.0f m", distMeters)
    }
}

/**
 * Creates custom BitmapDescriptor for Origin markers with neon colored circle & letter/label.
 */
private fun createNeonOriginMarkerIcon(label: String, colorHex: Long): BitmapDescriptor {
    val size = 96
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Glowing outer circle
    paint.color = colorHex.toInt()
    paint.alpha = 100
    canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)

    // Solid inner circle
    paint.alpha = 255
    canvas.drawCircle(size / 2f, size / 2f, size / 2.6f, paint)

    // Dark center background for text readability
    paint.color = android.graphics.Color.parseColor("#0B0E14")
    canvas.drawCircle(size / 2f, size / 2f, size / 3.8f, paint)

    // Text (Letter A, B, C...)
    paint.color = android.graphics.Color.WHITE
    paint.textSize = 32f
    paint.textAlign = Paint.Align.CENTER
    paint.isFakeBoldText = true

    val textY = (size / 2f) - ((paint.descent() + paint.ascent()) / 2f)
    canvas.drawText(label, size / 2f, textY, paint)

    return BitmapDescriptorFactory.fromBitmap(bitmap)
}

/**
 * Creates custom BitmapDescriptor for Central Meeting Point marker.
 */
private fun createCentralMeetingMarkerIcon(): BitmapDescriptor {
    val size = 120
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Outer glow ring
    paint.color = android.graphics.Color.parseColor("#00FF66")
    paint.alpha = 90
    canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)

    // Secondary pulse ring
    paint.color = android.graphics.Color.parseColor("#00E5FF")
    paint.alpha = 160
    canvas.drawCircle(size / 2f, size / 2f, size / 2.8f, paint)

    // Core bright star circle
    paint.color = android.graphics.Color.parseColor("#FFFFFF")
    paint.alpha = 255
    canvas.drawCircle(size / 2f, size / 2f, size / 4.5f, paint)

    return BitmapDescriptorFactory.fromBitmap(bitmap)
}
