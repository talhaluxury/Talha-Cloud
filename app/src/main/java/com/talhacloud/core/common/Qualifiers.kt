package com.talhacloud.core.common

import javax.inject.Qualifier

/** Coroutine scope that lives as long as the process. */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class ApplicationScope

/** Dispatcher for blocking file and network I/O. Injectable so tests can use virtual time. */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class IoDispatcher
