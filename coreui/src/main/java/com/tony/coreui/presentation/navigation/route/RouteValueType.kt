package com.tony.coreui.presentation.navigation.route

import android.os.Bundle
import androidx.navigation.NavType
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Strategy object used by [RouteArgument] to serialize route values and read them back from the
 * Navigation runtime. A custom serializer owns URI encoding and must return one encoded component.
 * Arguments are visible to the host and may be saved by Android. Keep sensitive data out of routes.
 */
interface RouteValueType<T> {
    val navType: NavType<*>

    fun serialize(value: T): String

    fun read(bundle: Bundle, key: String): T?
}

private class DefaultRouteValueType<T>(
    override val navType: NavType<*>,
    private val serializer: (T) -> String,
    private val reader: (Bundle, String) -> T?
) : RouteValueType<T> {
    override fun serialize(value: T): String = serializer(value)

    override fun read(bundle: Bundle, key: String): T? = reader(bundle, key)
}

/**
 * Built-in value types for the default CoreUI navigation route helpers.
 */
object RouteValueTypes {
    val String: RouteValueType<kotlin.String> = DefaultRouteValueType(
        navType = RouteStringType,
        serializer = { value -> encodeRouteText(value) },
        reader = Bundle::getString
    )

    val Long: RouteValueType<kotlin.Long> = DefaultRouteValueType(
        navType = NavType.LongType,
        serializer = { value -> value.toString() },
        reader = { bundle, key -> bundle.readPrimitive<kotlin.Long>(key) }
    )

    val Int: RouteValueType<kotlin.Int> = DefaultRouteValueType(
        navType = NavType.IntType,
        serializer = { value -> value.toString() },
        reader = { bundle, key -> bundle.readPrimitive<kotlin.Int>(key) }
    )

    val Boolean: RouteValueType<kotlin.Boolean> = DefaultRouteValueType(
        navType = NavType.BoolType,
        serializer = { value -> value.toString() },
        reader = { bundle, key -> bundle.readPrimitive<kotlin.Boolean>(key) }
    )

    val Float: RouteValueType<kotlin.Float> = DefaultRouteValueType(
        navType = NavType.FloatType,
        serializer = { value -> value.toString() },
        reader = { bundle, key -> bundle.readPrimitive<kotlin.Float>(key) }
    )

    /** Stores enum names as strings. Unknown restored names fall back to the argument default. */
    fun <T : Enum<T>> enum(enumClass: Class<T>): RouteValueType<T> = EnumRouteValueType(enumClass)

    fun <T> custom(
        navType: NavType<*>,
        serializer: (T) -> String,
        reader: (Bundle, String) -> T?
    ): RouteValueType<T> = DefaultRouteValueType(
        navType = navType,
        serializer = serializer,
        reader = reader
    )
}

private fun encodeRouteText(value: String): String =
    URLEncoder.encode(value, StandardCharsets.UTF_8.toString()).replace("+", "%20")

// Bundle's primitive getters collapse null to 0 or false, including explicitly null query values.
@Suppress("DEPRECATION")
private inline fun <reified T> Bundle.readPrimitive(key: String): T? = get(key) as? T

// AndroidX StringType parses the literal text "null" as null. In the DSL omission represents null.
private object RouteStringType : NavType<String?>(true) {
    override fun put(bundle: Bundle, key: String, value: String?) = bundle.putString(key, value)
    override fun get(bundle: Bundle, key: String): String? = bundle.getString(key)
    override fun parseValue(value: String): String = value
    override fun serializeAsValue(value: String?): String = encodeRouteText(value.orEmpty())
}

internal class EnumRouteValueType<T : Enum<T>>(enumClass: Class<T>) : RouteValueType<T> {
    private val byName = requireNotNull(enumClass.enumConstants).associateBy { it.name }
    override val navType = NavType.StringType
    override fun serialize(value: T): String = encodeRouteText(value.name)
    override fun read(bundle: Bundle, key: String): T? = byName[bundle.getString(key)]
}
