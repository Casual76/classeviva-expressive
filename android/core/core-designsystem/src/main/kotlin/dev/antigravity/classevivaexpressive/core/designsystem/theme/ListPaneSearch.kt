package dev.antigravity.classevivaexpressive.core.designsystem.theme

import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior

/**
 * Come sta a riposo la ricerca in alto di un elenco che, sullo schermo largo, vive nel pannello stretto accanto al
 * dettaglio (Bacheca, Compiti, Didattica, Documenti, Docenti).
 *
 * Il campo sempre aperto (`Automatic` con al piu' due vicini) lascia libero, dalla F8.107 dell'engine, il posto del
 * titolo agganciato intero anche quando il titolo grande e' ancora nella pagina: nel pannello stretto quel posto era
 * un vuoto di circa 100 dp fra «indietro» e «aggiorna» (o prima del pallino della sincronizzazione), come un tasto che
 * manca. Nel pannello la ricerca a riposo e' quindi la lente (`CollapseToButton`, come fa gia' l'engine quando i tasti
 * sono piu' di due): niente posto tenuto, i tasti stanno in fila sul bordo e il titolo agganciato ha il centro.
 * Con del testo cercato il campo resta aperto, perche' si veda cosa sta filtrando l'elenco.
 */
fun listPaneSearchBehavior(inPane: Boolean, query: String): FluidSearchBehavior =
  if (inPane && query.isBlank()) FluidSearchBehavior.CollapseToButton else FluidSearchBehavior.Automatic
