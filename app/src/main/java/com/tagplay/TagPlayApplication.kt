package com.tagplay

import android.app.Application

/**
 * Application entry point for TagPlay Android.
 *
 * Dependency wiring for ConfigRepository, Room database, and NFC/Media controllers
 * is added in subsequent Phase 2 tasks (P2-02+).
 */
class TagPlayApplication : Application()
