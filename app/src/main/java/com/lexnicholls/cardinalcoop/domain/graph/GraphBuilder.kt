package com.lexnicholls.cardinalcoop.domain.graph

import android.util.Log
import com.google.android.gms.maps.model.LatLng
import com.lexnicholls.cardinalcoop.data.model.OverpassResponse
import com.lexnicholls.cardinalcoop.domain.model.GraphEdge
import com.lexnicholls.cardinalcoop.domain.model.GraphNode
import com.lexnicholls.cardinalcoop.domain.model.RoadGraph
import java.util.ArrayDeque
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object GraphBuilder {

    private const val TAG = "CardinalGraph"
    private const val EARTH_RADIUS_METERS = 6371000.0
    const val MAX_SAFE_DISTANCE_METERS = 35_000.0 // 35 km safe threshold

    /**
     * Calculates Haversine distance in meters between two LatLng points.
     */
    fun haversineDistanceMeters(p1: LatLng, p2: LatLng): Double {
        val lat1Rad = Math.toRadians(p1.latitude)
        val lat2Rad = Math.toRadians(p2.latitude)
        val dLat = Math.toRadians(p2.latitude - p1.latitude)
        val dLon = Math.toRadians(p2.longitude - p1.longitude)

        val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(lat1Rad) * cos(lat2Rad) *
                sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return EARTH_RADIUS_METERS * c
    }

    /**
     * Computes the maximum pairwise Haversine distance in meters among a list of points.
     */
    fun computeMaxDistanceMeters(points: List<LatLng>): Double {
        if (points.size < 2) return 0.0
        var maxDist = 0.0
        for (i in points.indices) {
            for (j in i + 1 until points.size) {
                val dist = haversineDistanceMeters(points[i], points[j])
                if (dist > maxDist) {
                    maxDist = dist
                }
            }
        }
        val maxDistKm = maxDist / 1000.0
        Log.d(TAG, "Distancia máxima calculada entre orígenes: ${String.format("%.2f", maxDistKm)} km (${String.format("%.0f", maxDist)} m)")
        return maxDist
    }

    /**
     * Calculates bounding box ensuring a minimum padding margin of 0.015 degrees (~1.6 km) on short axes.
     */
    fun computeBoundingBox(points: List<LatLng>, minPaddingDegrees: Double = 0.015): BoundingBox? {
        if (points.isEmpty()) return null

        val minLat = points.minOf { it.latitude }
        val maxLat = points.maxOf { it.latitude }
        val minLon = points.minOf { it.longitude }
        val maxLon = points.maxOf { it.longitude }

        val latSpan = maxLat - minLat
        val lonSpan = maxLon - minLon

        val latPadding = maxOf(latSpan * 0.15, minPaddingDegrees)
        val lonPadding = maxOf(lonSpan * 0.15, minPaddingDegrees)

        val south = (minLat - latPadding).coerceAtLeast(-90.0)
        val north = (maxLat + latPadding).coerceAtMost(90.0)
        val west = (minLon - lonPadding).coerceAtLeast(-180.0)
        val east = (maxLon + lonPadding).coerceAtMost(180.0)

        val bbox = BoundingBox(south, west, north, east)
        Log.d(TAG, "BoundingBox calculado (margen min 0.015°): S=${bbox.south}, W=${bbox.west}, N=${bbox.north}, E=${bbox.east} (Área: ${String.format("%.4f", bbox.areaSquareDegrees())} deg²)")
        return bbox
    }

    /**
     * Generates lightweight Overpass QL query string filtering road dynamic levels by distance.
     */
    fun buildOverpassQuery(bbox: BoundingBox, maxDistanceMeters: Double = 0.0): String {
        val maxDistanceKm = maxDistanceMeters / 1000.0

        val highwayPattern = when {
            maxDistanceKm < 6.0 -> {
                "^(motorway|trunk|primary|secondary|tertiary|unclassified|residential|motorway_link|trunk_link|primary_link|secondary_link|tertiary_link)$"
            }
            maxDistanceKm <= 15.0 -> {
                "^(motorway|trunk|primary|secondary|tertiary|motorway_link|trunk_link|primary_link|secondary_link|tertiary_link)$"
            }
            else -> {
                "^(motorway|trunk|primary|secondary|motorway_link|trunk_link|primary_link|secondary_link)$"
            }
        }

        Log.d(TAG, "Construyendo query Overpass QL. Distancia max: ${String.format("%.2f", maxDistanceKm)} km. Filtro highway seleccionado: $highwayPattern")

        return """
            [out:json][timeout:45];
            (
              way["highway"~"$highwayPattern"](${bbox.south},${bbox.west},${bbox.north},${bbox.east});
            );
            out body;
            >;
            out skel qt;
        """.trimIndent()
    }

    /**
     * Parses Overpass API response into a fully bidirectional RoadGraph.
     * All edges are added in both directions (u -> v and v -> u) to prevent parallel carriageway disconnection.
     */
    fun parseOverpassResponse(response: OverpassResponse): RoadGraph {
        val nodeMap = mutableMapOf<Long, GraphNode>()
        val adjacency = mutableMapOf<Long, MutableList<GraphEdge>>()

        var nodeCount = 0
        var wayCount = 0

        for (element in response.elements) {
            if (element.type == "node" && element.lat != null && element.lon != null) {
                nodeCount++
                nodeMap[element.id] = GraphNode(
                    id = element.id,
                    latLng = LatLng(element.lat, element.lon)
                )
            } else if (element.type == "way") {
                wayCount++
            }
        }

        Log.d(TAG, "Parsing Overpass JSON: $nodeCount nodos recibidos, $wayCount vías (ways) recibidas")

        val validHighways = setOf(
            "motorway", "trunk", "primary", "secondary", "tertiary",
            "residential", "unclassified", "living_street",
            "motorway_link", "trunk_link", "primary_link", "secondary_link", "tertiary_link"
        )

        for (element in response.elements) {
            if (element.type == "way" && element.nodes != null && element.nodes.size > 1) {
                val highwayTag = element.tags?.get("highway")
                if (highwayTag != null && highwayTag in validHighways) {
                    val wayNodes = element.nodes

                    for (i in 0 until wayNodes.size - 1) {
                        val uId = wayNodes[i]
                        val vId = wayNodes[i + 1]

                        val uNode = nodeMap[uId]
                        val vNode = nodeMap[vId]

                        if (uNode != null && vNode != null) {
                            val dist = haversineDistanceMeters(uNode.latLng, vNode.latLng)

                            // Bidirectional edge addition for meeting point graph search
                            adjacency.getOrPut(uId) { mutableListOf() }.add(
                                GraphEdge(targetNodeId = vId, distanceMeters = dist, roadType = highwayTag)
                            )
                            adjacency.getOrPut(vId) { mutableListOf() }.add(
                                GraphEdge(targetNodeId = uId, distanceMeters = dist, roadType = highwayTag)
                            )
                        }
                    }
                }
            }
        }

        val totalGraphNodes = nodeMap.size
        val totalGraphEdges = adjacency.values.sumOf { it.size }
        Log.d(TAG, "Construcción del grafo completada: $totalGraphNodes nodos y $totalGraphEdges aristas (modo bidireccional activado para todas las vías)")

        return RoadGraph(nodes = nodeMap, adjacency = adjacency)
    }

    /**
     * Identifies the node IDs belonging to the largest connected component in the graph via BFS.
     */
    fun findLargestComponentNodes(graph: RoadGraph): Set<Long> {
        if (graph.isEmpty()) return emptySet()

        val visited = mutableSetOf<Long>()
        var largestComponent = emptySet<Long>()

        for (startNodeId in graph.nodes.keys) {
            if (startNodeId in visited) continue

            val currentComponent = mutableSetOf<Long>()
            val queue = ArrayDeque<Long>()
            queue.add(startNodeId)
            visited.add(startNodeId)
            currentComponent.add(startNodeId)

            while (queue.isNotEmpty()) {
                val curr = queue.poll() ?: break
                val neighbors = graph.adjacency[curr] ?: emptyList()
                for (edge in neighbors) {
                    val neighborId = edge.targetNodeId
                    if (visited.add(neighborId)) {
                        currentComponent.add(neighborId)
                        queue.add(neighborId)
                    }
                }
            }

            if (currentComponent.size > largestComponent.size) {
                largestComponent = currentComponent
            }
        }

        Log.d(TAG, "Componente conexo principal del grafo: ${largestComponent.size} nodos de un total de ${graph.nodes.size}")
        return largestComponent
    }

    /**
     * Finds the graph node nearest to a given LatLng location, skipping isolated nodes.
     */
    fun snapToNearestNode(location: LatLng, graph: RoadGraph): Long? {
        return snapToNearestNodeWithDistance(location, graph)?.first
    }

    /**
     * Finds the graph node nearest to a given LatLng location within the largest connected component.
     */
    fun snapToNearestNodeWithDistance(
        location: LatLng,
        graph: RoadGraph,
        allowedNodes: Set<Long>? = null
    ): Pair<Long, Double>? {
        if (graph.isEmpty()) return null

        val targetNodes = if (!allowedNodes.isNullOrEmpty()) allowedNodes else graph.nodes.keys

        var nearestNodeId: Long? = null
        var minDistance = Double.MAX_VALUE

        for (id in targetNodes) {
            val node = graph.nodes[id] ?: continue
            val hasEdges = (graph.adjacency[id]?.size ?: 0) >= 1
            if (hasEdges) {
                val dist = haversineDistanceMeters(location, node.latLng)
                if (dist < minDistance) {
                    minDistance = dist
                    nearestNodeId = id
                }
            }
        }

        return if (nearestNodeId != null) Pair(nearestNodeId, minDistance) else null
    }
}

data class BoundingBox(
    val south: Double,
    val west: Double,
    val north: Double,
    val east: Double
) {
    fun areaSquareDegrees(): Double = (north - south) * (east - west)

    fun toViewBoxString(): String = "$west,$north,$east,$south"
}
