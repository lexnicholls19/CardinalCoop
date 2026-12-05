package com.lexnicholls.cardinalcoop.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.maps.model.LatLng
import com.lexnicholls.cardinalcoop.data.model.NominatimPlace
import com.lexnicholls.cardinalcoop.data.network.GeocoderRepository
import com.lexnicholls.cardinalcoop.data.network.OverpassRepository
import com.lexnicholls.cardinalcoop.domain.algorithm.MultiSourceDijkstraEngine
import com.lexnicholls.cardinalcoop.domain.graph.GraphBuilder
import com.lexnicholls.cardinalcoop.domain.model.MeetingPointResult
import com.lexnicholls.cardinalcoop.domain.model.OptimizationCriterion
import com.lexnicholls.cardinalcoop.domain.model.OriginInfo
import com.lexnicholls.cardinalcoop.domain.model.RoadGraph
import com.lexnicholls.cardinalcoop.domain.model.SearchStatus
import com.lexnicholls.cardinalcoop.domain.model.SearchStepState
import com.lexnicholls.cardinalcoop.ui.theme.OriginNeonColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class NamedOrigin(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val latLng: LatLng,
    val isCurrentLocation: Boolean = false
)

data class MeetingPointUiState(
    val userOrigins: List<NamedOrigin> = emptyList(),
    val snappedOrigins: List<OriginInfo> = emptyList(),
    val roadGraph: RoadGraph? = null,
    val searchStatus: SearchStatus = SearchStatus.Idle,
    val stepState: SearchStepState = SearchStepState(),
    val criterion: OptimizationCriterion = OptimizationCriterion.MIN_SUM_DISTANCE,
    val animationSpeedMs: Long = 10L,
    val speedMultiplier: Float = 5.0f,
    val searchQuery: String = "",
    val searchResults: List<NominatimPlace> = emptyList(),
    val isSearching: Boolean = false,
    val activeRowIndex: Int? = null,
    val userLocation: LatLng? = null,
    val isFetchingLocation: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class MeetingPointViewModel @JvmOverloads constructor(
    application: Application,
    private val geocoderRepository: GeocoderRepository = GeocoderRepository(application),
    private val overpassRepository: OverpassRepository = OverpassRepository()
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(MeetingPointUiState())
    val uiState: StateFlow<MeetingPointUiState> = _uiState.asStateFlow()

    private var simulationJob: Job? = null
    private var searchJob: Job? = null

    fun updateUserLocation(location: LatLng) {
        _uiState.update { it.copy(userLocation = location) }
    }

    fun setIsFetchingLocation(fetching: Boolean) {
        _uiState.update { it.copy(isFetchingLocation = fetching) }
    }

    fun addCurrentLocationAsOrigin(customName: String = "Mi ubicación", location: LatLng? = null) {
        val loc = location ?: _uiState.value.userLocation ?: return
        cancelSimulation()

        val currentOrigins = _uiState.value.userOrigins.toMutableList()
        val existingIndex = currentOrigins.indexOfFirst { it.isCurrentLocation || it.name == "Mi ubicación" }

        if (existingIndex != -1) {
            currentOrigins[existingIndex] = currentOrigins[existingIndex].copy(
                name = customName,
                latLng = loc,
                isCurrentLocation = true
            )
        } else {
            currentOrigins.add(NamedOrigin(name = customName, latLng = loc, isCurrentLocation = true))
        }

        _uiState.update {
            it.copy(
                userOrigins = currentOrigins,
                snappedOrigins = emptyList(),
                searchStatus = SearchStatus.Idle,
                stepState = SearchStepState(),
                errorMessage = null
            )
        }
    }

    fun onSearchQueryChanged(query: String, rowIndex: Int? = null, currentViewBox: String? = null) {
        _uiState.update { it.copy(searchQuery = query, activeRowIndex = rowIndex) }
        searchJob?.cancel()

        if (query.trim().length < 2) {
            _uiState.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }

        searchJob = viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isSearching = true) }
            delay(400) // Debounce 400ms
            try {
                val results = geocoderRepository.searchPlaces(
                    query = query.trim(),
                    viewBoxString = currentViewBox
                )
                _uiState.update { it.copy(searchResults = results) }
            } catch (_: Exception) {
                _uiState.update { it.copy(searchResults = emptyList()) }
            } finally {
                _uiState.update { it.copy(isSearching = false) }
            }
        }
    }

    fun performSearch(queryToSearch: String? = null, currentViewBox: String? = null) {
        val q = queryToSearch ?: _uiState.value.searchQuery
        if (q.trim().length < 2) return

        searchJob?.cancel()
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isSearching = true) }
            try {
                val results = geocoderRepository.searchPlaces(
                    query = q.trim(),
                    viewBoxString = currentViewBox
                )
                _uiState.update { it.copy(searchResults = results) }
                if (results.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        selectSuggestion(results.first())
                    }
                } else {
                    _uiState.update {
                        it.copy(errorMessage = "No se encontraron resultados para '$q'. Intenta con otra dirección.")
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        searchResults = emptyList(),
                        errorMessage = "Error buscando dirección: ${e.localizedMessage}"
                    )
                }
            } finally {
                _uiState.update { it.copy(isSearching = false) }
            }
        }
    }

    fun selectSuggestion(place: NominatimPlace) {
        val lat = place.latDouble
        val lon = place.lonDouble
        if (lat == 0.0 && lon == 0.0) return

        cancelSimulation()
        val latLng = LatLng(lat, lon)
        val name = place.shortName.ifBlank { place.displayName }

        val currentOrigins = _uiState.value.userOrigins.toMutableList()
        val targetIndex = _uiState.value.activeRowIndex

        if (targetIndex != null && targetIndex in currentOrigins.indices) {
            currentOrigins[targetIndex] = NamedOrigin(name = name, latLng = latLng)
        } else {
            currentOrigins.add(NamedOrigin(name = name, latLng = latLng))
        }

        _uiState.update {
            it.copy(
                userOrigins = currentOrigins,
                snappedOrigins = emptyList(),
                searchStatus = SearchStatus.Idle,
                stepState = SearchStepState(),
                searchQuery = "",
                searchResults = emptyList(),
                activeRowIndex = null,
                errorMessage = null
            )
        }
    }

    fun clearSearchQuery() {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                searchQuery = "",
                searchResults = emptyList(),
                isSearching = false,
                activeRowIndex = null
            )
        }
    }

    fun addOrigin(namedOrigin: NamedOrigin) {
        cancelSimulation()
        val currentOrigins = _uiState.value.userOrigins.toMutableList()
        currentOrigins.add(namedOrigin)
        _uiState.update {
            it.copy(
                userOrigins = currentOrigins,
                snappedOrigins = emptyList(),
                searchStatus = SearchStatus.Idle,
                stepState = SearchStepState(),
                errorMessage = null
            )
        }
    }

    fun removeOrigin(index: Int) {
        if (index in _uiState.value.userOrigins.indices) {
            cancelSimulation()
            val currentOrigins = _uiState.value.userOrigins.toMutableList()
            currentOrigins.removeAt(index)
            _uiState.update {
                it.copy(
                    userOrigins = currentOrigins,
                    snappedOrigins = emptyList(),
                    searchStatus = SearchStatus.Idle,
                    stepState = SearchStepState(),
                    errorMessage = null
                )
            }
        }
    }

    fun clearOrigins() {
        cancelSimulation()
        _uiState.update {
            it.copy(
                userOrigins = emptyList(),
                snappedOrigins = emptyList(),
                roadGraph = null,
                searchStatus = SearchStatus.Idle,
                stepState = SearchStepState(),
                searchQuery = "",
                searchResults = emptyList(),
                activeRowIndex = null,
                errorMessage = null
            )
        }
    }

    fun setOptimizationCriterion(criterion: OptimizationCriterion) {
        _uiState.update { it.copy(criterion = criterion) }
        if (_uiState.value.userOrigins.size >= 2 && _uiState.value.searchStatus is SearchStatus.Found) {
            startMeetingSearch()
        }
    }

    fun setSpeedMultiplier(multiplier: Float) {
        val delayMs = ((11.0f - multiplier) * 4f).toLong().coerceIn(1L, 60L)
        _uiState.update {
            it.copy(
                speedMultiplier = multiplier,
                animationSpeedMs = delayMs
            )
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun startMeetingSearch() {
        val namedOrigins = _uiState.value.userOrigins
        if (namedOrigins.size < 2) {
            _uiState.update {
                it.copy(errorMessage = "Agrega al menos 2 puntos para buscar el centro de encuentro.")
            }
            return
        }

        val origins = namedOrigins.map { it.latLng }

        // Bounding Box & Safe Distance Validation (> 35 km)
        val maxDistMeters = GraphBuilder.computeMaxDistanceMeters(origins)
        if (maxDistMeters > GraphBuilder.MAX_SAFE_DISTANCE_METERS) {
            val distKm = String.format("%.1f", maxDistMeters / 1000.0)
            _uiState.update {
                it.copy(
                    searchStatus = SearchStatus.Idle,
                    statusMessage = null,
                    errorMessage = "Las ubicaciones están demasiado lejos ($distKm km > 35 km de diámetro) para descargar la red vial completa. Acerca los puntos para continuar."
                )
            }
            return
        }

        cancelSimulation()

        simulationJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                _uiState.update {
                    it.copy(
                        searchStatus = SearchStatus.LoadingGraph,
                        statusMessage = "Descargando red vial...",
                        errorMessage = null,
                        stepState = SearchStepState()
                    )
                }

                val bbox = GraphBuilder.computeBoundingBox(origins, minPaddingDegrees = 0.015)
                if (bbox == null) {
                    _uiState.update {
                        it.copy(
                            searchStatus = SearchStatus.Error("Error al calcular el área del mapa."),
                            statusMessage = null,
                            errorMessage = "Área inválida."
                        )
                    }
                    return@launch
                }

                if (bbox.areaSquareDegrees() > 0.15) {
                    _uiState.update {
                        it.copy(
                            searchStatus = SearchStatus.Idle,
                            statusMessage = null,
                            errorMessage = "El área seleccionada excede el tamaño máximo seguro. Acerca las ubicaciones."
                        )
                    }
                    return@launch
                }

                val query = GraphBuilder.buildOverpassQuery(bbox, maxDistMeters)
                val response = overpassRepository.fetchRoadNetwork(query)
                val graph = GraphBuilder.parseOverpassResponse(response)

                if (graph.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            searchStatus = SearchStatus.Error("No se encontraron vías de tránsito en la zona."),
                            statusMessage = null,
                            errorMessage = "No se encontraron vías navegables en OpenStreetMap para este sector."
                        )
                    }
                    return@launch
                }

                val largestComponentNodes = GraphBuilder.findLargestComponentNodes(graph)

                val originInfos = mutableListOf<OriginInfo>()
                for (i in origins.indices) {
                    val latLng = origins[i]
                    val snapResult = GraphBuilder.snapToNearestNodeWithDistance(latLng, graph, allowedNodes = largestComponentNodes)
                    val snappedId = snapResult?.first
                    val snapDistMeters = snapResult?.second ?: 0.0

                    if (snappedId == null) {
                        Log.d("CardinalGraph", "Snapping fallido para origen $i (${namedOrigins[i].name})")
                        _uiState.update {
                            it.copy(
                                searchStatus = SearchStatus.Error("No se pudo conectar el punto $i al grafo vial."),
                                statusMessage = null,
                                errorMessage = "Punto ${namedOrigins[i].name} demasiado alejado de las calles."
                            )
                        }
                        return@launch
                    }

                    val outgoingEdges = graph.adjacency[snappedId]?.size ?: 0
                    val originLabel = if (i < 26) ('A' + i).toString() else "${i + 1}"
                    Log.d("CardinalGraph", "Snapping Origen $originLabel (${namedOrigins[i].name}): enganchado a nodeId=$snappedId (Componente Conexo Principal) | Distancia pin-nodo: ${String.format("%.1f", snapDistMeters)} m | Aristas salientes: $outgoingEdges")

                    val colorHex = OriginNeonColors[i % OriginNeonColors.size]
                    originInfos.add(
                        OriginInfo(
                            id = i,
                            latLng = latLng,
                            snappedNodeId = snappedId,
                            colorHex = colorHex
                        )
                    )
                }

                _uiState.update {
                    it.copy(
                        roadGraph = graph,
                        snappedOrigins = originInfos,
                        searchStatus = SearchStatus.Simulating(0.5f),
                        statusMessage = "Calculando punto medio..."
                    )
                }

                // Run MultiSourceDijkstra directly on Dispatchers.Default (pure background computation)
                val finalResult = MultiSourceDijkstraEngine.calculateMeetingPoint(
                    graph = graph,
                    origins = originInfos,
                    criterion = _uiState.value.criterion
                )

                withContext(Dispatchers.Main) {
                    if (finalResult != null) {
                        _uiState.update {
                            it.copy(
                                searchStatus = SearchStatus.Found(finalResult),
                                statusMessage = null,
                                stepState = SearchStepState()
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                searchStatus = SearchStatus.Error("No hay ruta conectada entre los puntos."),
                                statusMessage = null,
                                errorMessage = "No se encontró un punto de encuentro accesible por la red vial."
                            )
                        }
                    }
                }

            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _uiState.update {
                        it.copy(
                            searchStatus = SearchStatus.Error(e.localizedMessage ?: "Error de red u Overpass"),
                            statusMessage = null,
                            errorMessage = "Error descargando red vial de OpenStreetMap: ${e.localizedMessage}"
                        )
                    }
                }
            }
        }
    }

    private fun cancelSimulation() {
        simulationJob?.cancel()
        simulationJob = null
    }

    override fun onCleared() {
        super.onCleared()
        cancelSimulation()
        searchJob?.cancel()
    }
}
