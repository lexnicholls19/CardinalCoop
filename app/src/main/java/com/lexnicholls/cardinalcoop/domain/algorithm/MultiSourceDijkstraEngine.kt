package com.lexnicholls.cardinalcoop.domain.algorithm

import android.util.Log
import com.google.android.gms.maps.model.LatLng
import com.lexnicholls.cardinalcoop.domain.model.MeetingPointResult
import com.lexnicholls.cardinalcoop.domain.model.OptimizationCriterion
import com.lexnicholls.cardinalcoop.domain.model.OriginInfo
import com.lexnicholls.cardinalcoop.domain.model.RoadGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.PriorityQueue

data class NodeDist(val nodeId: Long, val distance: Double) : Comparable<NodeDist> {
    override fun compareTo(other: NodeDist): Int = distance.compareTo(other.distance)
}

object MultiSourceDijkstraEngine {

    private const val TAG = "CardinalGraph"

    /**
     * Executes multi-source Dijkstra directly in the background (Dispatchers.Default)
     * without intermediate step emissions or main-thread rendering lag.
     */
    suspend fun calculateMeetingPoint(
        graph: RoadGraph,
        origins: List<OriginInfo>,
        criterion: OptimizationCriterion
    ): MeetingPointResult? = withContext(Dispatchers.Default) {
        if (graph.isEmpty() || origins.isEmpty()) {
            Log.d(TAG, "Dijkstra abortado: grafo o lista de orígenes vacía.")
            return@withContext null
        }

        val numOrigins = origins.size
        Log.d(TAG, "Ejecutando Dijkstra puro en segundo plano con $numOrigins orígenes...")

        val dist = Array(numOrigins) { mutableMapOf<Long, Double>() }
        val parent = Array(numOrigins) { mutableMapOf<Long, Long?>() }
        val pqs = Array(numOrigins) { PriorityQueue<NodeDist>() }

        for (i in 0 until numOrigins) {
            val startNodeId = origins[i].snappedNodeId
            dist[i][startNodeId] = 0.0
            parent[i][startNodeId] = null
            pqs[i].add(NodeDist(startNodeId, 0.0))
        }

        var bestMeetingNodeId: Long? = null
        var bestMeetingScore = Double.MAX_VALUE
        var totalSteps = 0
        var stopReason = "Cola de prioridad vacía (Búsqueda exhaustiva finalizada)"

        while (pqs.any { it.isNotEmpty() }) {
            var minOriginIndex = -1
            var minQueueDist = Double.MAX_VALUE

            for (i in 0 until numOrigins) {
                val head = pqs[i].peek()
                if (head != null && head.distance < minQueueDist) {
                    minQueueDist = head.distance
                    minOriginIndex = i
                }
            }

            if (minOriginIndex == -1) break

            val currentOrigin = minOriginIndex
            val currNodeDist = pqs[currentOrigin].poll() ?: break
            val uId = currNodeDist.nodeId
            val dU = currNodeDist.distance

            if (dU > (dist[currentOrigin][uId] ?: Double.MAX_VALUE)) continue

            var reachedByAll = true
            for (i in 0 until numOrigins) {
                if (!dist[i].containsKey(uId)) {
                    reachedByAll = false
                    break
                }
            }

            if (reachedByAll) {
                val score = computeScore(dist, uId, numOrigins, criterion)
                if (score < bestMeetingScore) {
                    bestMeetingScore = score
                    bestMeetingNodeId = uId
                }
            }

            if (bestMeetingNodeId != null && criterion == OptimizationCriterion.MINIMAX_DISTANCE) {
                var canImprove = false
                for (i in 0 until numOrigins) {
                    val headDist = pqs[i].peek()?.distance ?: Double.MAX_VALUE
                    if (headDist < bestMeetingScore) {
                        canImprove = true
                        break
                    }
                }
                if (!canImprove) {
                    stopReason = "Parada temprana (Umbral óptimo Minimax alcanzado)"
                    break
                }
            }

            val edges = graph.adjacency[uId] ?: emptyList()
            for (edge in edges) {
                val vId = edge.targetNodeId
                val newDist = dU + edge.distanceMeters
                val currentBestDist = dist[currentOrigin][vId] ?: Double.MAX_VALUE

                if (newDist < currentBestDist) {
                    dist[currentOrigin][vId] = newDist
                    parent[currentOrigin][vId] = uId
                    pqs[currentOrigin].add(NodeDist(vId, newDist))
                }
            }

            totalSteps++
        }

        if (bestMeetingNodeId == null) {
            for (nodeId in graph.nodes.keys) {
                var reachedAll = true
                for (i in 0 until numOrigins) {
                    if (!dist[i].containsKey(nodeId)) {
                        reachedAll = false
                        break
                    }
                }
                if (reachedAll) {
                    val score = computeScore(dist, nodeId, numOrigins, criterion)
                    if (score < bestMeetingScore) {
                        bestMeetingScore = score
                        bestMeetingNodeId = nodeId
                    }
                }
            }

            if (bestMeetingNodeId == null) {
                var maxOriginsReached = 0
                for (nodeId in graph.nodes.keys) {
                    val count = (0 until numOrigins).count { dist[it].containsKey(nodeId) }
                    if (count > maxOriginsReached) {
                        maxOriginsReached = count
                    }
                }

                if (maxOriginsReached >= 1) {
                    for (nodeId in graph.nodes.keys) {
                        val count = (0 until numOrigins).count { dist[it].containsKey(nodeId) }
                        if (count == maxOriginsReached) {
                            val score = computeScore(dist, nodeId, numOrigins, criterion)
                            if (score < bestMeetingScore) {
                                bestMeetingScore = score
                                bestMeetingNodeId = nodeId
                            }
                        }
                    }
                }
            }
        }

        for (i in 0 until numOrigins) {
            val count = dist[i].size
            val label = if (i < 26) ('A' + i).toString() else "${i + 1}"
            Log.d(TAG, "Origen $label exploró $count nodos en total.")
        }
        Log.d(TAG, "Dijkstra finalizado en segundo plano. Motivo: $stopReason | Pasos procesados: $totalSteps")

        val result = if (bestMeetingNodeId != null) {
            val meetingNode = graph.nodes[bestMeetingNodeId]!!
            val individualDistances = mutableMapOf<Int, Double>()
            val optimalRoutes = mutableMapOf<Int, List<LatLng>>()

            for (i in 0 until numOrigins) {
                val distMeters = dist[i][bestMeetingNodeId] ?: 0.0
                individualDistances[i] = distMeters

                val routePath = mutableListOf<LatLng>()
                var current: Long? = bestMeetingNodeId
                while (current != null) {
                    graph.nodes[current]?.latLng?.let { routePath.add(it) }
                    current = parent[i][current]
                }
                routePath.reverse()
                optimalRoutes[i] = routePath
            }

            val totalDist = individualDistances.values.sum()
            val maxDist = individualDistances.values.maxOrNull() ?: 0.0

            MeetingPointResult(
                meetingNodeId = bestMeetingNodeId,
                meetingLatLng = meetingNode.latLng,
                individualDistancesMeters = individualDistances,
                totalDistanceMeters = totalDist,
                maxDistanceMeters = maxDist,
                optimalRoutes = optimalRoutes,
                criterionUsed = criterion
            )
        } else {
            null
        }

        if (result != null) {
            Log.d(TAG, "Punto de encuentro central asignado: nodeId=${result.meetingNodeId}, latLng=${result.meetingLatLng} | Distancia total acumulada: ${String.format("%.1f", result.totalDistanceMeters)} m | Distancia máxima individual: ${String.format("%.1f", result.maxDistanceMeters)} m")
        } else {
            Log.d(TAG, "Dijkstra no encontró un punto de encuentro accesible entre todos los orígenes.")
        }

        return@withContext result
    }

    private fun computeScore(
        dist: Array<MutableMap<Long, Double>>,
        nodeId: Long,
        numOrigins: Int,
        criterion: OptimizationCriterion
    ): Double {
        return when (criterion) {
            OptimizationCriterion.MIN_SUM_DISTANCE -> {
                var sum = 0.0
                for (i in 0 until numOrigins) {
                    sum += dist[i][nodeId] ?: Double.MAX_VALUE
                }
                sum
            }
            OptimizationCriterion.MINIMAX_DISTANCE -> {
                var maxD = 0.0
                for (i in 0 until numOrigins) {
                    val d = dist[i][nodeId] ?: Double.MAX_VALUE
                    if (d > maxD) maxD = d
                }
                maxD
            }
        }
    }
}
