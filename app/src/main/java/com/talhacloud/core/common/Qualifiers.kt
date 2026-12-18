package com.talhacloud.core.common

import javax.inject.Qualifier

/** Coroutine scope that lives as long as the process. */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class ApplicationScope
