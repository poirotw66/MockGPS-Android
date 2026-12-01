package com.sora.mockgps.feature.routes.data

import com.sora.mockgps.core.model.Coordinate
import com.sora.mockgps.route.RouteExecution
import com.sora.mockgps.route.RouteExecutionState
import com.sora.mockgps.route.RoutePolyline
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteRepositoryBackupTest {
    @Test
    fun `reversed route survives source deletion and executes after backup restore`() = runBlocking {
        val sourceDao = SavedRouteTestDao()
        val repository = DefaultRouteRepository(sourceDao)
        val points = listOf(Coordinate(25.0, 121.0), Coordinate(25.01, 121.01))
        val source = repository.save("Outward", points)
        val reversed = repository.reverse(source.id, "Return")
        assertEquals(source.id, reversed.reversedFromRouteId)

        assertTrue(repository.deleteSavedRoute(source.id))
        assertNull(repository.getSavedRoute(source.id))
        assertNull(requireNotNull(repository.getSavedRoute(reversed.id)).reversedFromRouteId)

        val restoredDao = SavedRouteTestDao()
        val restoredRepository = DefaultRouteRepository(restoredDao)
        restoredRepository.restoreBackup(repository.exportBackup())
        val restoredId = restoredDao.getAllSavedRoutes().single().id
        val restored = requireNotNull(restoredRepository.getSavedRoute(restoredId))
        assertEquals("Return", restored.name)
        assertEquals(points.asReversed(), restored.points)
        assertNull(restored.reversedFromRouteId)

        val execution = RouteExecution(RoutePolyline(restored.points))
        assertEquals(points.last(), execution.start(0).position.coordinate)
        val moving = execution.advance(10_000)
        assertEquals(RouteExecutionState.RUNNING, moving.state)
        assertTrue(moving.progress.travelledMeters > 0)
        val arrival = execution.advance(1_000_000)
        assertEquals(RouteExecutionState.REACHED_END, arrival.state)
        assertEquals(points.first(), arrival.position.coordinate)
    }

    private class SavedRouteTestDao : RouteDao {
        private val saved = mutableMapOf<Long, SavedRouteEntity>()
        private var nextId = 1L

        override suspend fun getSavedRoute(id: Long) = saved[id]
        override suspend fun getAllSavedRoutes() = saved.values.toList()

        override suspend fun insertSavedRoute(entity: SavedRouteEntity): Long {
            val id = nextId++
            saved[id] = entity.copy(id = id)
            return id
        }

        override suspend fun updateReversedFromRouteId(id: Long, reversedFromRouteId: Long?): Int {
            val route = saved[id] ?: return 0
            saved[id] = route.copy(reversedFromRouteId = reversedFromRouteId)
            return 1
        }

        override suspend fun detachReversedRoutes(sourceId: Long): Int {
            val matches = saved.values.filter { it.reversedFromRouteId == sourceId }
            matches.forEach { updateReversedFromRouteId(it.id, null) }
            return matches.size
        }

        override suspend fun deleteSavedRouteById(id: Long) = if (saved.remove(id) != null) 1 else 0
        override suspend fun getAllRecentRoutes() = emptyList<RecentRouteEntity>()
        override suspend fun detachRecentRoutes(savedRouteId: Long) = 0
        override suspend fun trimRecentRoutes(maxEntries: Int) = 0

        override fun observeSavedRoutes(): Flow<List<SavedRouteSummaryEntity>> = emptyFlow()
        override fun observeRecentRoutes(): Flow<List<RecentRouteSummaryEntity>> = emptyFlow()
        override suspend fun renameSavedRoute(id: Long, name: String, updatedAt: Long): Int = unsupported()
        override suspend fun insertRecentRoute(entity: RecentRouteEntity): Long = unsupported()
        override suspend fun getRecentRoute(id: Long): RecentRouteEntity? = unsupported()
        override suspend fun getRecentRouteByGeometry(geometry: String): RecentRouteEntity? = unsupported()
        override suspend fun refreshRecentRoute(id: Long, name: String, usedAt: Long, savedRouteId: Long?): Int = unsupported()
        override suspend fun deleteRecentRouteById(id: Long): Int = unsupported()
        override suspend fun clearRecentRoutesInternal(): Unit = unsupported()
        override suspend fun clearSavedRoutesInternal(): Unit = unsupported()

        private fun unsupported(): Nothing = error("Only saved-route backup operations are exercised by this test.")
    }
}
