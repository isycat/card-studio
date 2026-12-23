package com.isycat.cardstudio.kit.platform

/**
 * Runs [block] holding [lock], so no other thread runs a block holding it at the same time: Java's `synchronized` on the
 * desktop. The browser has one thread, so there it just runs [block].
 */
expect inline fun <T> locked(lock: Any, block: () -> T): T
