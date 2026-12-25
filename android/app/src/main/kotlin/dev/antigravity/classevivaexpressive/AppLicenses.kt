package dev.antigravity.classevivaexpressive

import dev.antigravity.fluidengine.ui.fluid.FluidLicense

/** Le librerie che chiedono un avviso e non stanno negli elenchi dell'engine: nei crediti delle Impostazioni. */
internal val AppLicensesItalian: List<FluidLicense> = listOf(
  FluidLicense(
    name = "Protocol Buffers",
    author = "Google Inc. — Copyright 2008",
    licence = "BSD-3-Clause",
    url = "https://github.com/protocolbuffers/protobuf",
    role = "Il formato in cui l'app conserva le impostazioni sul telefono.",
    maven = "androidx.datastore:datastore-preferences-external-protobuf",
  ),
)
