package com.supernova.launcher

// Older installs had a home prompt or an existing layout. Welcome itself seeds
// a layout, so count that layout only once the user has made us their home.
internal fun canSkipWelcome(
    hasItems: Boolean,
    seeded: Boolean,
    homePromptShown: Boolean,
    holdsHome: Boolean
): Boolean = homePromptShown || (hasItems && (!seeded || holdsHome))
