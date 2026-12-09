package org.jetbrains.skiko

internal external fun getApplicationWindowCount(): Int

/**
 * Posts an application-defined event that does nothing, to make the application's event loop handle one more event.
 */
internal external fun postDummyApplicationEvent()
