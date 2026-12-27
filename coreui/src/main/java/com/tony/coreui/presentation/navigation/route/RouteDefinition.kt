package com.tony.coreui.presentation.navigation.route

import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry

/**
 * Strongly modeled route contract used by the default CoreUI navigation stack.
 *
 * A route definition owns its path pattern, query arguments, validation rules, and helpers for
 * building concrete route strings.
 */
class RouteDefinition(
    val baseRoute: String,
    arguments: List<RouteArgument<*>> = emptyList()
) {
    val pathArguments: List<RouteArgument<*>> = arguments.filter {
        it.location == RouteArgumentLocation.PATH
    }

    val queryArguments: List<RouteArgument<*>> = arguments.filter {
        it.location == RouteArgumentLocation.QUERY
    }

    val allArguments: List<RouteArgument<*>> = arguments.toList()

    val routePattern: String = buildString {
        append(baseRoute)
        pathArguments.forEach { argument ->
            append("/")
            append(argument.patternSegment())
        }
        if (queryArguments.isNotEmpty()) {
            append("?")
            append(
                queryArguments.joinToString("&") { argument ->
                    "${argument.name}={${argument.name}}"
                }
            )
        }
    }

    private val argumentsByName = allArguments.associateBy { it.name }

    init {
        require(baseRoute.isNotBlank()) { "RouteDefinition baseRoute cannot be blank." }
        val duplicateNames = allArguments
            .groupBy(RouteArgument<*>::name)
            .filterValues { it.size > 1 }
            .keys
        require(duplicateNames.isEmpty()) {
            "RouteDefinition '$baseRoute' contains duplicate arguments: ${duplicateNames.joinToString()}."
        }
    }

    val navArguments: List<NamedNavArgument> = allArguments.map(RouteArgument<*>::asNamedNavArgument)

    fun createRoute(vararg values: RouteValue<*>): String = createRoute(values.toList())

    fun createRoute(values: Iterable<RouteValue<*>>): String {
        val valuesByName = mutableMapOf<String, RouteValue<*>>()
        for (value in values) {
            val argument = value.argument
            require(contains(argument)) {
                "Unregistered or incompatible argument '${argument.name}' for route '$baseRoute'."
            }
            require(valuesByName.put(argument.name, value) == null) {
                "Duplicate argument '${argument.name}' for route '$baseRoute'."
            }
        }

        val renderedPath = buildString {
            append(baseRoute)
            pathArguments.forEach { argument ->
                val routeValue = valuesByName[argument.name]
                    ?: error("Missing required path argument '${argument.name}' for route '$baseRoute'.")
                append("/")
                append(routeValue.serialize())
            }
        }

        val queryParts = queryArguments.mapNotNull { argument ->
            val routeValue = valuesByName[argument.name]
            val encoded = routeValue?.serialize() ?: argument.serializeDefault()
            check(encoded != null || argument.nullable) {
                "Missing required query argument '${argument.name}' for route '$baseRoute'."
            }
            encoded?.let { "${argument.name}=$it" }
        }

        return if (queryParts.isEmpty()) renderedPath else "$renderedPath?${queryParts.joinToString("&")}"
    }

    /** Checks the full descriptor including its location, codec and default policy. */
    fun contains(argument: RouteArgument<*>): Boolean = argumentsByName[argument.name] == argument

    fun <T> requireArgument(backStackEntry: NavBackStackEntry, argument: RouteArgument<T>): T {
        return getArgument(backStackEntry, argument)
            ?: error("Argument '${argument.name}' was missing from route '$baseRoute'.")
    }

    fun <T> getArgument(backStackEntry: NavBackStackEntry, argument: RouteArgument<T>): T? {
        require(contains(argument)) {
            "Argument '${argument.name}' is not registered on route '$baseRoute'."
        }
        val bundle = backStackEntry.arguments ?: return argument.defaultValue
        return argument.valueType.read(bundle, argument.name) ?: argument.defaultValue
    }

    override fun toString(): String = routePattern

    private fun <T> RouteValue<T>.serialize(): String? {
        check(value != null || argument.location == RouteArgumentLocation.QUERY) {
            "Path argument '${argument.name}' on route '$baseRoute' cannot be null."
        }
        return value?.let(argument.valueType::serialize)
    }

    private fun <T> RouteArgument<T>.serializeDefault(): String? = defaultValue?.let(valueType::serialize)
}

fun route(
    baseRoute: String,
    vararg arguments: RouteArgument<*>
): RouteDefinition = RouteDefinition(
    baseRoute = baseRoute,
    arguments = arguments.toList()
)
