package dev.antigravity.classevivaexpressive.wear.watchapp

import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchDeliveryNoticesItalian
import dev.antigravity.fluidengine.ui.fluid.FluidLicense

/**
 * Le librerie della prima installazione dell'app orologio (`:wear-delivery-phone`) nei crediti delle Impostazioni,
 * accanto a quelle dell'engine: l'avviso deve viaggiare con l'APK.
 */
val WatchDeliveryLicensesItalian: List<FluidLicense> = WatchDeliveryNoticesItalian.map { notice ->
  FluidLicense(name = notice.name, author = notice.author, licence = notice.licence, url = notice.url, role = notice.role)
}
