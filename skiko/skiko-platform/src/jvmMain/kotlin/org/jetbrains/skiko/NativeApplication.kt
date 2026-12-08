package org.jetbrains.skiko

internal external fun getApplicationWindowCount(): Int

internal external fun getApplicationWindowsDescription(): String

internal external fun getApplicationStateDescription(): String

// Temporary diagnostics
internal external fun getObjectReferrersDescription(pointer: Long): String

// Temporary diagnostics
internal external fun postDummyApplicationEvent()
