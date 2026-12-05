package com.example.cardinalcoop.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cardinalcoop.data.model.NominatimPlace
import com.example.cardinalcoop.data.network.NominatimApiService
import com.example.cardinalcoop.data.network.OverpassRepository
import com.example.cardinalcoop.domain.algorithm.MultiSourceDijkstraEngine
import com.example.cardinalcoop.domain.graph.GraphBuilder
import com.example.cardinalcoop.domain.model.MeetingPointResult
import com.example.cardinalcoop.domain.model.OptimizationCriterion
import com.example.cardinalcoop.domain.model.OriginInfo
import com.example.cardinalcoop.domain.model.RoadGraph
import com.example.cardinalcoop.domain.model.SearchStatus
import com.example.cardinalcoop.domain.model.SearchStepState
import com.example.cardinalcoop.ui.theme.OriginNeonColors
import com.google.android.gms.maps.model.LatLng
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
    val latLng: LatLng
)

data class MeetingPointUiState(
    val userOrigins: List<NamedOrigin> = emptyList(),
    val snappedOrigins: List<OriginInfo> = emptyList(),
    val roadGraph: RoadGraph? = null,
    val searchStatus: SearchStatus = SearchStatus.Idle,
    val stepState: SearchStepState = SearchStepState(),
    val criterion: OptimizationCriterion = OptimizationCriterion.MIN_SUM_DISTANCE,
    val animationSpeedMs: Long = 10L, // Delay per step in ms
    val speedMultiplier: Float = 5.0f,
    val searchQuery: String = "",
    val searchResults: List<NominatimPlace> = emptyList(),
    val isSearching: Boolean = false,
    val activeRowIndex: Int? = null, // Index of row being typed in (null = active new row at end)
    val errorMessage: String? = null
)

class MeetingPointViewModel(
    private val overpassRepository: OverpassRepository = OverpassRepository(),
    private val nominatimApiService: NominatimApiService = NominatimApiService.create()
) : ViewModel() {

    private val _uiState = MutableStateFlow(MeetingPointUiState())
    val uiState: StateFlow<MeetingPointUiState> = _uiState.asStateFlow()

    private var simulationJob: Job? = null
    private var searchJob: Job? = null

    fun onSearchQueryChanged(query: String, rowIndex: Int? = null) {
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
                val results = nominatimApiService.searchPlaces(query = query.trim())
                _uiState.update { it.copy(searchResults = results) }
            } catch (_: Exception) {
                _uiState.update { it.copy(searchResults = emptyList()) }
            } finally {
                _uiState.update { it.copy(isSearching = false) }
            }
        }
    }

    fun performSearch(queryToSearch: String? = null) {
        val q = queryToSearch ?: _uiState.value.searchQuery
        if (q.trim().length < 2) return

        searchJob?.cancel()
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isSearching = true) }
            try {
                val results = nominatimApiService.searchPlaces(query = q.trim())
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
        cancelSimulation()

        simulationJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                _uiState.update {
                    it.copy(
                        searchStatus = SearchStatus.LoadingGraph,
                        errorMessage = null,
                        stepState = SearchStepState()
                    )
                }

                val bbox = GraphBuilder.computeBoundingBox(origins, paddingRatio = 0.25)
                if (bbox == null) {
                    _uiState.update {
                        it.copy(
                            searchStatus = SearchStatus.Error("Error al calcular el área del mapa."),
                            errorMessage = "Área inválida."
                        )
                    }
                    return@launch
                }

                if (bbox.areaSquareDegrees() > 0.15) {
                    _uiState.update {
                        it.copy(
                            searchStatus = SearchStatus.Idle,
                            errorMessage = "El área seleccionada es muy grande. Acerca las ubicaciones para evitar descargas masivas."
                        )
                    }
                    return@launch
                }

                val maxDistMeters = GraphBuilder.computeMaxDistanceMeters(origins)
                val query = GraphBuilder.buildOverpassQuery(bbox, maxDistMeters)
                val response = overpassRepository.fetchRoadNetwork(query)
                val graph = GraphBuilder.parseOverpassResponse(response)

                if (graph.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            searchStatus = SearchStatus.Error("No se encontraron vías de tránsito en la zona."),
                            errorMessage = "No se encontraron vías navegables en OpenStreetMap para este sector."
                        )
                    }
                    return@launch
                }

                val originInfos = mutableListOf<OriginInfo>()
                for (i in origins.indices) {
                    val latLng = origins[i]
                    val snappedId = GraphBuilder.snapToNearestNode(latLng, graph)
                    if (snappedId == null) {
                        _uiState.update {
                            it.copy(
                                searchStatus = SearchStatus.Error("No se pudo conectar el punto $i al grafo vial."),
                                errorMessage = "Punto ${namedOrigins[i].name} demasiado alejado de las calles."
                            )
                        }
                        return@launch
                    }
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
                        searchStatus = SearchStatus.Simulating(0f)
                    )
                }

                var finalResult: MeetingPointResult? = null

                MultiSourceDijkstraEngine.runStepByStepDijkstra(
                    graph = graph,
                    origins = originInfos,
                    criterion = _uiState.value.criterion,
                    stepDelayMsMsProvider = { _uiState.value.animationSpeedMs },
                    onComplete = { result ->
                        finalResult = result
                    }
                ).collect { stepState ->
                    _uiState.update { state ->
                        state.copy(
                            stepState = stepState,
                            searchStatus = SearchStatus.Simulating(stepState.progressRatio)
                        )
                    }
                }

                withContext(Dispatchers.Main) {
                    if (finalResult != null) {
                        _uiState.update {
                            it.copy(
                                searchStatus = SearchStatus.Found(finalResult!!),
                                stepState = SearchStepState() // Clear frontier lines after completion to free memory
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                searchStatus = SearchStatus.Error("No hay ruta conectada entre los puntos."),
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
