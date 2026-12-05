package com.example.cardinalcoop.domain.algorithm

import com.example.cardinalcoop.domain.model.MeetingPointResult
import com.example.cardinalcoop.domain.model.OptimizationCriterion
import com.example.cardinalcoop.domain.model.OriginInfo
import com.example.cardinalcoop.domain.model.RoadGraph
import com.example.cardinalcoop.domain.model.SearchStepState
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.PriorityQueue

data class NodeDist(val nodeId: Long, val distance: Double) : Comparable<NodeDist> {
    override fun compareTo(other: NodeDist): Int = distance.compareTo(other.distance)
}

object MultiSourceDijkstraEngine {

    private const val MAX_VISUAL_FRONTIER_EDGES = 150

    /**
     * Executes multi-source Dijkstra step-by-step and emits SearchStepState updates.
     * Keeps a bounded rolling window of visual frontier segments to prevent OutOfMemory crashes.
     */
    fun runStepByStepDijkstra(
        graph: RoadGraph,
        origins: List<OriginInfo>,
        criterion: OptimizationCriterion,
        stepDelayMsMsProvider: () -> Long,
        onComplete: (MeetingPointResult?) -> Unit
    ): Flow<SearchStepState> = flow {
        if (graph.isEmpty() || origins.isEmpty()) {
            onComplete(null)
            return@flow
        }

        val numOrigins = origins.size

        // Distance maps for each origin: originIndex -> (nodeId -> minDistance)
        val dist = Array(numOrigins) { mutableMapOf<Long, Double>() }

        // Parent pointers for route reconstruction: originIndex -> (nodeId -> parentNodeId)
        val parent = Array(numOrigins) { mutableMapOf<Long, Long?>() }

        // Priority queues for each origin
        val pqs = Array(numOrigins) { PriorityQueue<NodeDist>() }

        // Visual rolling window of frontier edges per origin to prevent OOM
        val exploredEdgesMap = mutableMapOf<Int, MutableList<Pair<LatLng, LatLng>>>()
        for (i in 0 until numOrigins) {
            exploredEdgesMap[i] = mutableListOf()
        }

        // Initialize queues for each origin
        for (i in 0 until numOrigins) {
            val startNodeId = origins[i].snappedNodeId
            dist[i][startNodeId] = 0.0
            parent[i][startNodeId] = null
            pqs[i].add(NodeDist(startNodeId, 0.0))
        }

        var bestMeetingNodeId: Long? = null
        var bestMeetingScore = Double.MAX_VALUE
        var totalSteps = 0
        var batchStepCounter = 0

        while (pqs.any { it.isNotEmpty() }) {
            // Pick origin with smallest current distance at queue front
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

            // Add explored segment to rolling window (capped to prevent OOM)
            val pId = parent[currentOrigin][uId]
            if (pId != null) {
                val pNode = graph.nodes[pId]
                val uNode = graph.nodes[uId]
                if (pNode != null && uNode != null) {
                    val list = exploredEdgesMap[currentOrigin]
                    if (list != null) {
                        if (list.size >= MAX_VISUAL_FRONTIER_EDGES) {
                            list.removeAt(0)
                        }
                        list.add(Pair(pNode.latLng, uNode.latLng))
                    }
                }
            }

            // Check if uId reached by all origins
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

            // Early exit if best candidate exists and all active queue heads exceed best candidate score
            if (bestMeetingNodeId != null && criterion == OptimizationCriterion.MINIMAX_DISTANCE) {
                var canImprove = false
                for (i in 0 until numOrigins) {
                    val headDist = pqs[i].peek()?.distance ?: Double.MAX_VALUE
                    if (headDist < bestMeetingScore) {
                        canImprove = true
                        break
                    }
                }
                if (!canImprove) break
            }

            // Expand edges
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
            batchStepCounter++

            // Emit updates every 50 steps for smooth 60 FPS performance without memory lag
            if (batchStepCounter >= 50) {
                batchStepCounter = 0
                val candidateLatLng = bestMeetingNodeId?.let { graph.nodes[it]?.latLng }
                val stepState = SearchStepState(
                    exploredEdgesPerOrigin = exploredEdgesMap.mapValues { it.value.toList() },
                    currentCandidateLatLng = candidateLatLng,
                    expandedCount = totalSteps,
                    progressRatio = (totalSteps / (graph.nodes.size.toFloat() * numOrigins)).coerceIn(0f, 1f)
                )
                emit(stepState)

                val delayMs = stepDelayMsMsProvider()
                if (delayMs > 0) {
                    delay(delayMs)
                }
            }
        }

        // Final candidate search across all graph nodes
        if (bestMeetingNodeId == null) {
            // First try nodes reached by all origins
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

            // Fallback: If no single node is reached by ALL origins, pick the node reached by maximum number of origins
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

        val result = if (bestMeetingNodeId != null) {
            val meetingNode = graph.nodes[bestMeetingNodeId]!!
            val individualDistances = mutableMapOf<Int, Double>()
            val optimalRoutes = mutableMapOf<Int, List<LatLng>>()

            for (i in 0 until numOrigins) {
                val distMeters = dist[i][bestMeetingNodeId] ?: 0.0
                individualDistances[i] = distMeters

                // Reconstruct route path backwards from meeting node to start node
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

        onComplete(result)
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
