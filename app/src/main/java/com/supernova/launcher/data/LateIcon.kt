package com.supernova.launcher.data

import android.graphics.drawable.DrawableWrapper

// An icon still being drawn (IconThread): nothing until `drawable` is set,
// then that, wherever it is showing. It has no size of its own meanwhile,
// so it is for views of a fixed one. One view at a time: a drawable
// redraws only the last it was given to.
class LateIcon : DrawableWrapper(null)
