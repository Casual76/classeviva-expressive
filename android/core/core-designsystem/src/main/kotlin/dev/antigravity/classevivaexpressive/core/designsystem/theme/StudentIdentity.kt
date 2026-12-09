package dev.antigravity.classevivaexpressive.core.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.fluidengine.ui.fluid.FluidAvatar
import dev.antigravity.fluidengine.ui.fluid.FluidAvatarDefaults
import java.text.BreakIterator
import java.util.Locale

/**
 * Chi e' lo studente, scritto in un modo solo in tutta l'app: il nome mostrato, le iniziali e la chiave del colore
 * dell'avatar. Le Impostazioni (che leggevano solo `profile.name`, «ALESSIO», con la «A» verde acqua) e l'hub
 * «Altro» (nome e cognome, «AP» verde) passano entrambi da [studentIdentity].
 *
 * @property displayName il nome intero, nome e cognome; «Studente» se il profilo non ne ha.
 * @property firstName il primo nome, per il saluto della Home («Ciao, Alessio»); «Studente» se manca il nome di
 *   battesimo, anche quando c'e' il cognome.
 * @property initials l'iniziale del primo nome e quella del cognome («AP»); vuote senza nome (l'avatar mostra la
 *   sagoma di una persona).
 * @property avatarKey la chiave del colore ([dev.antigravity.fluidengine.ui.fluid.FluidIdentityColors]): il nome
 *   intero in minuscolo, cosi' «ALESSIO PAMPALONI» e «Alessio Pampaloni» sono la stessa persona.
 */
@Immutable
data class StudentIdentity(
  val displayName: String,
  val firstName: String,
  val initials: String,
  val avatarKey: String,
) {
  /** Vero se il profilo ha un nome; altrimenti [displayName] e' il segnaposto. */
  val hasName: Boolean get() = avatarKey.isNotEmpty()

  /**
   * Il testo da cui il monogramma di [FluidAvatar] ricava proprio [initials]: le iniziali separate da uno spazio.
   * L'avatar dell'engine prende la prima e l'ultima parola di un nome, e per «Maria Grazia De Luca» direbbe «ML»;
   * qui le iniziali le decide l'app, e il test controlla che il disegno sia quello.
   */
  val avatarName: String get() = graphemes(initials).joinToString(" ")
}

/** Il segnaposto di un profilo senza nome. */
const val StudentPlaceholderName: String = "Studente"

/**
 * L'identita' dello studente da [name] (i nomi) e [surname] (il cognome), come li da' Classeviva: spesso in maiuscolo.
 *
 * Spazi in testa, in coda e doppi (anche quelli non separabili) si tolgono. Un nome tutto maiuscolo o tutto minuscolo
 * prende l'iniziale maiuscola a ogni parola, anche dopo un trattino o un apostrofo («ANNA-MARIA D'ANGELO» →
 * «Anna-Maria D'Angelo»); uno scritto gia' con le sue maiuscole («McDonald») resta com'e'. Le iniziali sono quella del
 * primo nome e quella del cognome; senza cognome, del primo e dell'ultimo nome.
 */
fun studentIdentity(name: String, surname: String = ""): StudentIdentity {
  val given = words(name)
  val family = words(surname)
  val all = given + family
  if (all.isEmpty()) {
    return StudentIdentity(StudentPlaceholderName, StudentPlaceholderName, initials = "", avatarKey = "")
  }
  val display = all.joinToString(" ")
  val initialWords = when {
    given.isNotEmpty() && family.isNotEmpty() -> listOf(given.first(), family.first())
    all.size >= 2 -> listOf(all.first(), all.last())
    else -> listOf(all.first())
  }
  return StudentIdentity(
    displayName = display,
    // Solo un nome di battesimo saluta: col solo cognome la Home direbbe «Ciao, Rossi».
    firstName = given.firstOrNull() ?: StudentPlaceholderName,
    initials = initialWords.mapNotNull(::firstLetter).joinToString(""),
    avatarKey = display.lowercase(Locale.ROOT),
  )
}

/** L'identita' di questo profilo: vedi [studentIdentity]. */
fun StudentProfile.identity(): StudentIdentity = studentIdentity(name, surname)

/** L'avatar dello studente: le sue [StudentIdentity.initials] sul colore della sua [StudentIdentity.avatarKey]. */
@Composable
fun StudentAvatar(
  identity: StudentIdentity,
  modifier: Modifier = Modifier,
  size: Dp = FluidAvatarDefaults.Size,
) {
  FluidAvatar(name = identity.avatarName, key = identity.avatarKey, size = size, modifier = modifier)
}

private val Spaces = Regex("[\\s\\u00A0\\u2007\\u202F]+")

/** Caratteri invisibili che arrivano copiando un nome (spazio a larghezza zero, BOM, joiner). */
private val Invisible = Regex("[\\u200B\\u200C\\u200D\\u2060\\uFEFF]")

private fun words(text: String): List<String> {
  val clean = text.replace(Invisible, "").replace(Spaces, " ").trim()
  if (clean.isEmpty()) return emptyList()
  val shouted = clean.none(Char::isLowerCase) || clean.none(Char::isUpperCase)
  val cased = if (shouted) titleCase(clean) else clean
  return cased.split(' ')
}

private fun titleCase(text: String): String {
  val lower = text.lowercase(Locale.ITALIAN)
  val out = StringBuilder(lower.length)
  var boundary = true
  for (c in lower) {
    if (boundary && c.isLetter()) {
      out.append(c.titlecase(Locale.ITALIAN))
      boundary = false
    } else {
      out.append(c)
      if (c == ' ' || c == '-' || c == '\'' || c == '’') boundary = true
      else if (c.isLetter()) boundary = false
    }
  }
  return out.toString()
}

/** Il primo grafema di [word] che comincia con una lettera o una cifra, in maiuscolo; null se non c'e'. */
private fun firstLetter(word: String): String? =
  graphemes(word).firstOrNull { Character.isLetterOrDigit(it.codePointAt(0)) }?.uppercase(Locale.ROOT)
    ?.let { graphemes(it).firstOrNull() ?: it }

private fun graphemes(text: String): List<String> {
  if (text.isEmpty()) return emptyList()
  val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
  iterator.setText(text)
  val out = ArrayList<String>()
  var start = iterator.first()
  var end = iterator.next()
  while (end != BreakIterator.DONE) {
    out += text.substring(start, end)
    start = end
    end = iterator.next()
  }
  return out
}
