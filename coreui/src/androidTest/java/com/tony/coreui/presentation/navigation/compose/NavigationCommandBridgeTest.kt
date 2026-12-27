package com.tony.coreui.presentation.navigation.compose

import androidx.activity.ComponentActivity
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.tony.coreui.data.navigation.NavigationManagerImpl
import com.tony.coreui.presentation.navigation.NavigationOptions
import com.tony.coreui.presentation.navigation.route.RouteValueTypes
import com.tony.coreui.presentation.navigation.route.booleanQueryArgument
import com.tony.coreui.presentation.navigation.route.customQueryArgument
import com.tony.coreui.presentation.navigation.route.enumQueryArgument
import com.tony.coreui.presentation.navigation.route.floatQueryArgument
import com.tony.coreui.presentation.navigation.route.intPathArgument
import com.tony.coreui.presentation.navigation.route.intQueryArgument
import com.tony.coreui.presentation.navigation.route.longQueryArgument
import com.tony.coreui.presentation.navigation.route.route
import com.tony.coreui.presentation.navigation.route.stringPathArgument
import com.tony.coreui.presentation.navigation.route.stringQueryArgument
import com.tony.coreui.presentation.navigation.route.with
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test

class NavigationCommandBridgeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private enum class Filter { ALL, RECENT }

    private val manager = NavigationManagerImpl()
    private lateinit var controller: NavHostController
    private val filter = enumQueryArgument("filter", Filter::class.java, defaultValue = Filter.ALL)
    private val library = route("library", filter)
    private val id = intPathArgument("id")
    private val tag = stringQueryArgument("tag", nullable = true)
    private val album = route("album", id, tag)
    private val title = stringPathArgument("title")
    private val page = intQueryArgument("page", nullable = true)
    private val size = longQueryArgument("size", nullable = true)
    private val rating = floatQueryArgument("rating", nullable = true)
    private val exact = booleanQueryArgument("exact", nullable = true)
    private data class Label(val value: String)
    private val label = customQueryArgument(
        "label",
        RouteValueTypes.custom(
            navType = RouteValueTypes.String.navType,
            serializer = { value: Label -> RouteValueTypes.String.serialize(value.value) },
            reader = { bundle, key -> bundle.getString(key)?.let(::Label) }
        ),
        nullable = true
    )
    private val search = route("search", title, tag, page, size, rating, exact, label)
    private val generation = mutableIntStateOf(0)

    private fun attach() {
        compose.setContent {
            key(generation.intValue) {
                val restored = remember { if (::controller.isInitialized) controller.saveState() else null }
                val host = rememberNavController()
                controller = remember(host) { host.apply { restoreState(restored) } }
                NavigationCommandBridge(manager, controller)
                NavHost(controller, startDestination = library.routePattern) {
                    composable(library.routePattern, library.navArguments) {}
                    composable(album.routePattern, album.navArguments) {}
                    composable(search.routePattern, search.navArguments) {}
                }
            }
        }
        compose.waitForIdle()
    }

    private fun entry() = requireNotNull(controller.currentBackStackEntry)

    @Test
    fun startupDoubleTapBackAndReset_useActualStackAndTypedArguments() {
        manager.navigate(album, id with 42)
        manager.navigate("album/042")
        attach()
        compose.runOnIdle {
            assertEquals(42, album.requireArgument(entry(), id))
            assertThrows(IllegalArgumentException::class.java) {
                album.getArgument(entry(), stringPathArgument("id"))
            }
            assertEquals(album.routePattern, manager.currentRoute.value)
            assertEquals(library.routePattern, controller.previousBackStackEntry?.destination?.route)
            manager.navigate(album, id with 43)
        }
        compose.runOnIdle {
            assertEquals(43, album.requireArgument(entry(), id))
            manager.navigateUp()
        }
        compose.runOnIdle {
            assertEquals(42, album.requireArgument(entry(), id))
            manager.navigateAndClearBackStack(album, id with 42)
        }
        compose.runOnIdle {
            assertEquals(42, album.requireArgument(entry(), id))
            assertNull(controller.previousBackStackEntry)
            manager.navigate("invalid")
            manager.popBackStack("absent")
            manager.navigate("album/77", NavigationOptions(extras = mapOf("ignored" to 1)))
            manager.navigate(album, id with 52)
        }
        compose.runOnIdle {
            assertEquals(52, album.requireArgument(entry(), id))
            assertEquals(42, album.requireArgument(requireNotNull(controller.previousBackStackEntry), id))
            manager.navigateAndClearBackStack(album, id with 52)
        }
        compose.runOnIdle { assertNull(controller.previousBackStackEntry) }
    }

    @Test
    fun enumDefaults_unknownRestoredNames_andOmittedOptionalFilters() {
        attach()
        compose.runOnIdle {
            assertEquals(Filter.ALL, library.requireArgument(entry(), filter))
            manager.navigate("library?filter=RENAMED")
        }
        compose.runOnIdle {
            assertEquals("RENAMED", entry().arguments?.getString("filter"))
            generation.intValue++
        }
        compose.runOnIdle {
            assertEquals(Filter.ALL, library.requireArgument(entry(), filter))
            manager.navigate(album, id with 1, tag with "blue")
            manager.navigate(album, id with 1)
        }
        compose.runOnIdle {
            assertNull(album.getArgument(entry(), tag))
            assertEquals("blue", album.getArgument(requireNotNull(controller.previousBackStackEntry), tag))
        }
    }

    @Test
    fun stringsAndNullablePrimitives_roundTripIncludingControllerRestoration() {
        attach()
        for (text in listOf("", "null", "Café 🎵 /?#&=+ %25%2F")) {
            compose.runOnIdle {
                manager.navigate(search, title with text, tag with text, label with Label(text))
            }
            compose.runOnIdle {
                assertEquals(text, search.requireArgument(entry(), title))
                assertEquals(text, search.requireArgument(entry(), tag))
                assertEquals(Label(text), search.requireArgument(entry(), label))
                assertNull(search.getArgument(entry(), page))
                assertNull(search.getArgument(entry(), size))
                assertNull(search.getArgument(entry(), rating))
                assertNull(search.getArgument(entry(), exact))
            }
        }
        compose.runOnIdle {
            manager.navigate(
                search, title with "%2F", tag with "null", page with 0,
                size with Long.MAX_VALUE, rating with 0.5f, exact with false, label with Label("%/?")
            )
        }
        compose.runOnIdle { generation.intValue++ }
        compose.runOnIdle {
            assertEquals("%2F", search.requireArgument(entry(), title))
            assertEquals("null", search.requireArgument(entry(), tag))
            assertEquals(Label("%/?"), search.requireArgument(entry(), label))
            assertEquals(0, search.requireArgument(entry(), page))
            assertEquals(Long.MAX_VALUE, search.requireArgument(entry(), size))
            assertEquals(0.5f, search.requireArgument(entry(), rating), 0f)
            assertEquals(false, search.requireArgument(entry(), exact))
        }
    }
}
