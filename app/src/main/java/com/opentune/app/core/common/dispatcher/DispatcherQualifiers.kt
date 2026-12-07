package com.opentune.app.core.common.dispatcher

import javax.inject.Qualifier

/** Injected dispatcher for blocking IO (disk, database, network). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

/** Injected dispatcher for CPU-bound work. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DefaultDispatcher

/** Application-lifetime scope for work that must outlive any screen. Never use GlobalScope. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
