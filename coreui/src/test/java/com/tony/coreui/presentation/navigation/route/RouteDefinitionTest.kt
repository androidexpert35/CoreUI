package com.tony.coreui.presentation.navigation.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteDefinitionTest {

    private val albumIdArgument = longPathArgument("albumId")
    private val highlightArgument = booleanQueryArgument(
        name = "highlight",
        defaultValue = false
    )
    private val artistArgument = stringQueryArgument(
        name = "artistName",
        nullable = true
    )

    private val albumRoute = route(
        baseRoute = "album",
        albumIdArgument,
        highlightArgument,
        artistArgument
    )

    @Test
    fun routePattern_includesPathAndQueryArguments() {
        assertEquals(
            "album/{albumId}?highlight={highlight}&artistName={artistName}",
            albumRoute.routePattern
        )
    }

    @Test
    fun createRoute_serializesRegisteredArgumentsOnly() {
        val result = albumRoute.createRoute(
            albumIdArgument with 42L,
            highlightArgument with true,
            artistArgument with "Boards of Canada"
        )

        assertEquals(
            "album/42?highlight=true&artistName=Boards%20of%20Canada",
            result
        )
    }

    @Test
    fun createRoute_omitsOptionalQueryArgumentsWhenNotProvided() {
        val result = albumRoute.createRoute(
            albumIdArgument with 42L
        )

        assertEquals("album/42?highlight=false", result)
    }

    @Test
    fun duplicateAndIncompatibleValues_areRejectedBeforeAnySerialization() {
        var serializations = 0
        val prefix = customPathArgument(
            "prefix",
            RouteValueTypes.custom<String>(
                navType = androidx.navigation.NavType.StringType,
                serializer = { serializations++; it },
                reader = { bundle, key -> bundle.getString(key) }
            )
        )
        val id = intPathArgument("id")
        val definition = route("album", prefix, id)
        val wrongType = stringPathArgument("id")
        val wrongLocation = intQueryArgument("id")
        assertFalse(definition.contains(wrongType))
        assertFalse(definition.contains(wrongLocation))
        for (invalid in listOf(wrongType with "7", wrongLocation with 7, id with 8)) {
            val failure = assertThrows(IllegalArgumentException::class.java) {
                definition.createRoute(prefix with "artist", id with 7, invalid)
            }
            assertTrue(failure.message.orEmpty().contains("album"))
            assertTrue(failure.message.orEmpty().contains("id"))
        }
        assertEquals(0, serializations)
    }

    @Test
    fun nullablePrimitiveQueries_allowOmissionWithoutInventingDefaults() {
        val definition = route(
            "search",
            intQueryArgument("page", nullable = true),
            longQueryArgument("id", nullable = true),
            floatQueryArgument("rating", nullable = true),
            booleanQueryArgument("exact", nullable = true)
        )
        assertEquals("search", definition.createRoute())
        definition.navArguments.forEach {
            assertTrue(it.argument.isNullable)
            assertTrue(it.argument.type.isNullableAllowed)
            assertFalse(it.argument.isDefaultValuePresent)
        }
    }

    private enum class Filter { ALL }

    @Test
    fun enumDefault_matchesStringStorage() {
        val filter = enumQueryArgument("filter", Filter::class.java, defaultValue = Filter.ALL)
        val definition = route("library", filter)
        assertEquals("ALL", definition.navArguments.single().argument.defaultValue)
        assertEquals("library?filter=ALL", definition.createRoute())
    }
}
