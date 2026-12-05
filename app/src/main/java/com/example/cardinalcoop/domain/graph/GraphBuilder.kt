package com.example.cardinalcoop.domain.graph

import com.example.cardinalcoop.data.model.OverpassElement
import com.example.cardinalcoop.data.model.OverpassResponse
import com.example.cardinalcoop.domain.model.GraphEdge
import com.example.cardinalcoop.domain.model.GraphNode
import com.example.cardinalcoop.domain.model.RoadGraph
import com.google.android.gms.maps.model.LatLng
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object GraphBuilder {

    private const val EARTH_RADIUS_METERS = 6371000.0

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
        return maxDist
    }

    /**
     * Calculates bounding box with generous padding for Overpass API query.
     */
    fun computeBoundingBox(points: List<LatLng>, paddingRatio: Double = 0.25): BoundingBox? {
        if (points.isEmpty()) return null

        val minLat = points.minOf { it.latitude }
        val maxLat = points.maxOf { it.latitude }
        val minLon = points.minOf { it.longitude }
        val maxLon = points.maxOf { it.longitude }

        val latDiff = maxOf(maxLat - minLat, 0.015)
        val lonDiff = maxOf(maxLon - minLon, 0.015)

        val latPadding = latDiff * paddingRatio
        val lonPadding = lonDiff * paddingRatio

        val south = (minLat - latPadding).coerceAtLeast(-90.0)
        val north = (maxLat + latPadding).coerceAtMost(90.0)
        val west = (minLon - lonPadding).coerceAtLeast(-180.0)
        val east = (maxLon + lonPadding).coerceAtMost(180.0)

        return BoundingBox(south, west, north, east)
    }

    /**
     * Generates Overpass QL query string including residential and connecting roads.
     * Excludes non-drivable footways, paths and steps to maintain high speed.
     */
    fun buildOverpassQuery(bbox: BoundingBox, maxDistanceMeters: Double = 0.0): String {
        val highwayPattern = "^(motorway|trunk|primary|secondary|tertiary|residential|unclassified|living_street|motorway_link|trunk_link|primary_link|secondary_link|tertiary_link)$"

        return """
            [out:json][timeout:25];
            (
              way["highway"~"$highwayPattern"](${bbox.south},${bbox.west},${bbox.north},${bbox.east});
            );
            out body;
            >;
            out skel qt;
        """.trimIndent()
    }

    /**
     * Parses Overpass API response into a connected RoadGraph.
     */
    fun parseOverpassResponse(response: OverpassResponse): RoadGraph {
        val nodeMap = mutableMapOf<Long, GraphNode>()
        val adjacency = mutableMapOf<Long, MutableList<GraphEdge>>()

        // First pass: extract nodes
        for (element in response.elements) {
            if (element.type == "node" && element.lat != null && element.lon != null) {
                nodeMap[element.id] = GraphNode(
                    id = element.id,
                    latLng = LatLng(element.lat, element.lon)
                )
            }
        }

        val validHighways = setOf(
            "motorway", "trunk", "primary", "secondary", "tertiary",
            "residential", "unclassified", "living_street",
            "motorway_link", "trunk_link", "primary_link", "secondary_link", "tertiary_link"
        )

        // Second pass: extract ways and construct edges
        for (element in response.elements) {
            if (element.type == "way" && element.nodes != null && element.nodes.size > 1) {
                val highwayTag = element.tags?.get("highway")
                if (highwayTag != null && highwayTag in validHighways) {
                    val isMotorwayOneWay = highwayTag == "motorway" || highwayTag == "motorway_link"
                    val isOneWayTag = element.tags["oneway"] in setOf("yes", "1", "true")
                    val isOneWay = isMotorwayOneWay || isOneWayTag
                    val wayNodes = element.nodes

                    for (i in 0 until wayNodes.size - 1) {
                        val uId = wayNodes[i]
                        val vId = wayNodes[i + 1]

                        val uNode = nodeMap[uId]
                        val vNode = nodeMap[vId]

                        if (uNode != null && vNode != null) {
                            val dist = haversineDistanceMeters(uNode.latLng, vNode.latLng)

                            adjacency.getOrPut(uId) { mutableListOf() }.add(
                                GraphEdge(targetNodeId = vId, distanceMeters = dist, roadType = highwayTag)
                            )

                            // For urban/local roads, build bidirectional connections to ensure full connectivity
                            if (!isOneWay || highwayTag == "residential" || highwayTag == "living_street" || highwayTag == "tertiary" || highwayTag == "unclassified") {
                                adjacency.getOrPut(vId) { mutableListOf() }.add(
                                    GraphEdge(targetNodeId = uId, distanceMeters = dist, roadType = highwayTag)
                                )
                            }
                        }
                    }
                }
            }
        }

        return RoadGraph(nodes = nodeMap, adjacency = adjacency)
    }

    /**
     * Finds the graph node nearest to a given LatLng location, skipping isolated nodes.
     */
    fun snapToNearestNode(location: LatLng, graph: RoadGraph): Long? {
        if (graph.isEmpty()) return null

        var nearestNodeId: Long? = null
        var minDistance = Double.MAX_VALUE

        for ((id, node) in graph.nodes) {
            val hasEdges = graph.adjacency[id]?.isNotEmpty() == true
            if (hasEdges) {
                val dist = haversineDistanceMeters(location, node.latLng)
                if (dist < minDistance) {
                    minDistance = dist
                    nearestNodeId = id
                }
            }
        }

        return nearestNodeId
    }
}

data class BoundingBox(
    val south: Double,
    val west: Double,
    val north: Double,
    val east: Double
) {
    /**
     * Returns approximate area in square degrees to prevent overly massive queries.
     */
    fun areaSquareDegrees(): Double = (north - south) * (east - west)
}
