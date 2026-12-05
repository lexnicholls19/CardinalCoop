package com.lexnicholls.cardinalcoop.domain.model

import com.google.android.gms.maps.model.LatLng

/**
 * Node in the road network graph.
 */
data class GraphNode(
    val id: Long,
    val latLng: LatLng
)

/**
 * Weighted edge representing a street segment.
 */
data class GraphEdge(
    val targetNodeId: Long,
    val distanceMeters: Double,
    val roadType: String = "road"
)

/**
 * Entire road network graph.
 */
data class RoadGraph(
    val nodes: Map<Long, GraphNode>,
    val adjacency: Map<Long, List<GraphEdge>>
) {
    fun isEmpty(): Boolean = nodes.isEmpty()
}

/**
 * Optimization criteria for meeting point calculation.
 */
enum class OptimizationCriterion(val label: String, val description: String) {
    MIN_SUM_DISTANCE(
        label = "Distancia Total Mínima",
        description = "Minimiza la suma acumulada de las distancias de todos los usuarios."
    ),
    MINIMAX_DISTANCE(
        label = "Equitativo (Minimax)",
        description = "Minimiza la distancia del participante que viajaría más lejos."
    )
}

/**
 * Information about each origin point added by the user.
 */
data class OriginInfo(
    val id: Int,
    val latLng: LatLng,
    val snappedNodeId: Long,
    val colorHex: Long
)

/**
 * State of the meeting point search simulation.
 */
sealed class SearchStatus {
    object Idle : SearchStatus()
    object LoadingGraph : SearchStatus()
    data class Simulating(val progress: Float) : SearchStatus()
    data class Found(val result: MeetingPointResult) : SearchStatus()
    data class Error(val message: String) : SearchStatus()
}

/**
 * Encapsulates the step-by-step state of multi-source Dijkstra visualization.
 */
data class SearchStepState(
    val exploredEdgesPerOrigin: Map<Int, List<Pair<LatLng, LatLng>>> = emptyMap(),
    val currentCandidateLatLng: LatLng? = null,
    val expandedCount: Int = 0,
    val progressRatio: Float = 0f
)

/**
 * Final optimal meeting point calculation result.
 */
data class MeetingPointResult(
    val meetingNodeId: Long,
    val meetingLatLng: LatLng,
    val individualDistancesMeters: Map<Int, Double>,
    val totalDistanceMeters: Double,
    val maxDistanceMeters: Double,
    val optimalRoutes: Map<Int, List<LatLng>>, // originIndex -> list of LatLng path
    val criterionUsed: OptimizationCriterion
)
