package com.sora.mockgps.feature.routes.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sora.mockgps.core.model.Coordinate
import com.sora.mockgps.feature.favorites.data.FavoriteLocationDatabase
import com.sora.mockgps.route.RouteExecution
import com.sora.mockgps.route.RouteExecutionState
import com.sora.mockgps.route.RoutePolyline
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RouteBackupInstrumentedTest {
    @Test
    fun deletingTheSourceKeepsTheReversedRoutePlayableAfterBackupRestore() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val points = listOf(Coordinate(25.0, 121.0), Coordinate(25.01, 121.01))
        val serialized = withDatabase(context) { database ->
            val repository = DefaultRouteRepository(database.routeDao())
            val source = repository.save("Outward", points)
            val reversed = repository.reverse(source.id, "Return")
            assertEquals(source.id, reversed.reversedFromRouteId)

            assertTrue(repository.deleteSavedRoute(source.id))
            assertNull(repository.getSavedRoute(source.id))
            assertNull(requireNotNull(repository.getSavedRoute(reversed.id)).reversedFromRouteId)
            repository.exportBackup()
        }

        withDatabase(context) { database ->
            val repository = DefaultRouteRepository(database.routeDao())
            repository.restoreBackup(serialized)
            val summary = repository.savedRoutes.first().single()
            val restored = requireNotNull(repository.getSavedRoute(summary.id))
            assertEquals("Return", restored.name)
            assertEquals(points.asReversed(), restored.points)
            assertNull(restored.reversedFromRouteId)

            val playback = RouteExecution(RoutePolyline(restored.points))
            assertEquals(points.last(), playback.start(0).position.coordinate)
            assertTrue(playback.advance(10_000).progress.travelledMeters > 0)
            val end = playback.advance(1_000_000)
            assertEquals(RouteExecutionState.REACHED_END, end.state)
            assertEquals(points.first(), end.position.coordinate)
        }
    }

    private suspend fun <T> withDatabase(context: Context, block: suspend (FavoriteLocationDatabase) -> T): T {
        val database = Room.inMemoryDatabaseBuilder(context, FavoriteLocationDatabase::class.java).build()
        return try {
            block(database)
        } finally {
            database.close()
        }
    }
}
