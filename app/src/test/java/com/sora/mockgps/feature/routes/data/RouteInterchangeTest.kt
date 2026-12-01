package com.sora.mockgps.feature.routes.data

import com.sora.mockgps.core.model.Coordinate
import com.sora.mockgps.feature.routes.domain.RecentRoute
import com.sora.mockgps.feature.routes.domain.RouteBackup
import com.sora.mockgps.feature.routes.domain.SavedRoute
import com.sora.mockgps.route.RouteExecution
import com.sora.mockgps.route.RouteExecutionState
import com.sora.mockgps.route.RoutePolyline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteInterchangeTest {
    private val points = listOf(
        Coordinate(25.033964, 121.564468),
        Coordinate(25.047675, 121.517055),
    )

    @Test
    fun `geometry and GPX round trip exact coordinates`() {
        assertEquals(points, RouteGeometryCodec.decode(RouteGeometryCodec.encode(points)))

        val imported = RouteGpxInterchange.import(RouteGpxInterchange.export("Morning ride", points))

        assertEquals("Morning ride", imported.name)
        assertEquals(points, imported.points)
    }

    @Test
    fun `GPX rejects unsafe declarations and incomplete geometry`() {
        val unsafe = "<!DOCTYPE gpx [<!ENTITY test SYSTEM 'file:///secret'>]><gpx/>"
        val incomplete = "<gpx xmlns=\"http://www.topografix.com/GPX/1/1\"><trk><trkseg><trkpt lat=\"25\"/></trkseg></trk></gpx>"

        assertFails { RouteGpxInterchange.import(unsafe) }
        assertFails { RouteGpxInterchange.import(incomplete) }
    }

    @Test
    fun `GPX exposes separate tracks and segments in file order`() {
        val serialized = """
            <gpx xmlns="http://www.topografix.com/GPX/1/1">
              <metadata><name>File name</name></metadata>
              <trk>
                <name>Morning</name>
                <trkseg><trkpt lat="25" lon="121"/><trkpt lat="25.01" lon="121"/></trkseg>
                <trkseg><trkpt lat="26" lon="121"/><trkpt lat="26.01" lon="121"/></trkseg>
              </trk>
              <trk>
                <name>Evening</name>
                <trkseg><trkpt lat="48" lon="2"/></trkseg>
                <trkseg><trkpt lat="49" lon="2"/><trkpt lat="49.01" lon="2"/></trkseg>
              </trk>
            </gpx>
        """.trimIndent()
        val segments = RouteGpxInterchange.importSegments(serialized)

        assertEquals(listOf(1 to 1, 1 to 2, 2 to 2), segments.map { it.trackNumber to it.segmentNumber })
        assertEquals(listOf("Morning", "Morning", "Evening"), segments.map { it.route.name })
        assertEquals(
            listOf(
                listOf(Coordinate(25.0, 121.0), Coordinate(25.01, 121.0)),
                listOf(Coordinate(26.0, 121.0), Coordinate(26.01, 121.0)),
                listOf(Coordinate(49.0, 2.0), Coordinate(49.01, 2.0)),
            ),
            segments.map { it.route.points },
        )
        assertFails { RouteGpxInterchange.import(serialized) }
    }

    @Test
    fun `backup round trip preserves reverse and recent route linkage`() {
        val backup = RouteBackup(
            savedRoutes = listOf(
                SavedRoute(4, "Outward", points, 5_000.0, 10, 20),
                SavedRoute(8, "Return", points.asReversed(), 5_000.0, 30, 40, reversedFromRouteId = 4),
            ),
            recentRoutes = listOf(RecentRoute(12, "Return", points.asReversed(), 5_000.0, 50, 8)),
        )

        assertEquals(backup, RouteBackupJson.decode(RouteBackupJson.encode(backup)))
    }

    @Test
    fun `legacy backup with a deleted source retains playable reversed geometry`() {
        val serialized = """
            {"version":1,"savedRoutes":[{"id":8,"name":"Return","geometry":[[25.01,121.01],[25,121]],
            "distanceMeters":1500,"createdAt":30,"updatedAt":40,"reversedFromRouteId":4}],"recentRoutes":[]}
        """.trimIndent()
        val restored = RouteBackupJson.decode(serialized).savedRoutes.single()

        assertNull(restored.reversedFromRouteId)
        val playback = RouteExecution(RoutePolyline(restored.points))
        assertEquals(Coordinate(25.01, 121.01), playback.start(0).position.coordinate)
        assertTrue(playback.advance(10_000).progress.travelledMeters > 0)
        val end = playback.advance(1_000_000)
        assertEquals(RouteExecutionState.REACHED_END, end.state)
        assertEquals(Coordinate(25.0, 121.0), end.position.coordinate)
    }

    @Test
    fun `backup rejects unknown fields dangling recent links and invalid coordinates`() {
        assertFails {
            RouteBackupJson.decode("""{"version":1,"savedRoutes":[],"recentRoutes":[],"extra":true}""")
        }
        assertFails {
            RouteBackupJson.decode(
                """{"version":1,"savedRoutes":[],"recentRoutes":[{"id":1,"name":"x","geometry":[[25,121],[25.1,121.1]],"distanceMeters":5,"usedAt":0,"savedRouteId":7}]}""",
            )
        }
        assertFails { RouteGeometryCodec.decode("[[91,121],[25,121]]") }
    }

    private fun assertFails(block: () -> Unit) {
        val result = runCatching(block)
        assertTrue("Expected validation to fail", result.isFailure)
    }
}
