package com.noop.location

import com.noop.analytics.RouteMath
import com.noop.analytics.RouteMath.LatLng
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class GpsSessionTest {
    private val a = LatLng(51.500, -0.120)
    private val b = LatLng(51.501, -0.120)
    private val farAway = LatLng(51.550, -0.120) // ~5.5 km on: a bus ride taken during the pause
    private val farAwayNext = LatLng(51.551, -0.120)

    @After fun reset() { GpsSession.stop() }

    @Test fun travelDuringAPauseIsNotDistance() {
        GpsSession.start(System.currentTimeMillis(), "Running")
        GpsSession.append(a)
        GpsSession.append(b)
        GpsSession.pause()
        GpsSession.append(LatLng(51.52, -0.120)) // ignored while paused
        GpsSession.resume()
        GpsSession.append(farAway)
        GpsSession.append(farAwayNext)

        val final = GpsSession.stop()
        val moved = RouteMath.haversineMeters(a, b) + RouteMath.haversineMeters(farAway, farAwayNext)
        assertEquals(moved, final.distanceM, 0.001)
        assertEquals(listOf(a, b, farAway, farAwayNext), final.track)
    }

    @Test fun withoutAPauseDistanceIsTheWholeRoute() {
        GpsSession.start(System.currentTimeMillis(), "Running")
        val route = listOf(a, b, farAway)
        route.forEach(GpsSession::append)
        assertEquals(RouteMath.totalMeters(route), GpsSession.stop().distanceM, 0.001)
    }
}
