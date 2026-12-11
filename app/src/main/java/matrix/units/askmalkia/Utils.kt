package matrix.units.askmalkia

import matrix.units.askmalkia.BuildConfig

fun isAppInDebugMode(): Boolean {
    return BuildConfig.DEBUG
}

fun serverUri(): String {
    return ffiGetServerUri(isAppInDebugMode())
}