package dev.antigravity.classevivaexpressive.core.designsystem.theme

import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.fluidengine.ui.fluid.FluidIdentityColors
import dev.antigravity.fluidengine.ui.fluid.fluidMonogram
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Il nome, le iniziali e il colore dello studente vengono da una funzione sola: le Impostazioni mostravano «ALESSIO»
 * con la «A» verde acqua, l'hub «Altro» «ALESSIO PAMPALONI» con «AP» verde (collaudo Tab S9, 8.0.0-beta.1).
 */
class StudentIdentityTest {

  @Test
  fun `nome e cognome danno il nome intero e le due iniziali`() {
    val identity = studentIdentity("ALESSIO", "PAMPALONI")
    assertEquals("Alessio Pampaloni", identity.displayName)
    assertEquals("Alessio", identity.firstName)
    assertEquals("AP", identity.initials)
    assertTrue(identity.hasName)
  }

  @Test
  fun `le Impostazioni e l'hub Altro, partendo dallo stesso profilo, mostrano la stessa persona`() {
    val profile = StudentProfile(name = "ALESSIO", surname = "PAMPALONI")
    val settings = profile.identity()
    val moreHub = studentIdentity(profile.name, profile.surname)
    assertEquals(settings, moreHub)
    assertEquals(FluidIdentityColors.colorFor(settings.avatarKey), FluidIdentityColors.colorFor(moreHub.avatarKey))
  }

  @Test
  fun `il nome da solo da' una iniziale`() {
    val identity = studentIdentity("ALESSIO")
    assertEquals("Alessio", identity.displayName)
    assertEquals("Alessio", identity.firstName)
    assertEquals("A", identity.initials)
  }

  @Test
  fun `con piu' nomi contano il primo nome e il cognome`() {
    val identity = studentIdentity("MARIA GRAZIA", "DE LUCA")
    assertEquals("Maria Grazia De Luca", identity.displayName)
    assertEquals("Maria", identity.firstName)
    assertEquals("MD", identity.initials)
    // Senza il cognome a parte, il primo e l'ultimo nome.
    assertEquals("MR", studentIdentity("Maria Grazia Rossi").initials)
    assertEquals("MG", studentIdentity("Maria Grazia").initials)
  }

  @Test
  fun `spazi e maiuscole non cambiano la persona`() {
    val shouted = studentIdentity("ALESSIO", "PAMPALONI")
    val messy = studentIdentity("  alessio\t", " pampaloni  ")
    assertEquals("Alessio Pampaloni", messy.displayName)
    assertEquals(shouted, messy)
    assertEquals("Anna Maria", studentIdentity("ANNA   MARIA").displayName)
    // Apostrofi e trattini: la lettera dopo resta maiuscola.
    val compound = studentIdentity("ANNA-MARIA", "D'ANGELO")
    assertEquals("Anna-Maria D'Angelo", compound.displayName)
    assertEquals("AD", compound.initials)
    // Un nome gia' scritto con le sue maiuscole si rispetta.
    assertEquals("Ronald McDonald", studentIdentity("Ronald", "McDonald").displayName)
    // I caratteri invisibili di un copia e incolla non restano nel nome.
    assertEquals(shouted, studentIdentity("﻿ALESSIO​", "PAMPA​LONI"))
  }

  @Test
  fun `la stringa vuota da' Studente senza iniziali`() {
    for (identity in listOf(studentIdentity(""), studentIdentity("   ", " "), StudentProfile().identity())) {
      assertEquals("Studente", identity.displayName)
      assertEquals("Studente", identity.firstName)
      assertEquals("", identity.initials)
      assertEquals("", identity.avatarName)
      assertFalse(identity.hasName)
    }
    // Il cognome da solo e' comunque un nome.
    assertEquals("R", studentIdentity("", "ROSSI").initials)
  }

  @Test
  fun `senza nome il saluto non usa il cognome`() {
    // «Ciao, Rossi» suona come un appello: senza nome di battesimo il saluto resta «Ciao, Studente», come prima.
    val identity = studentIdentity("", "ROSSI")
    assertEquals("Studente", identity.firstName)
    assertEquals("Rossi", identity.displayName)
    assertTrue(identity.hasName)
  }

  @Test
  fun `i caratteri accentati restano interi`() {
    val identity = studentIdentity("NICCOLÒ", "ÈRBA")
    assertEquals("Niccolò Èrba", identity.displayName)
    assertEquals("NÈ", identity.initials)
    assertEquals("Élodie", studentIdentity("élodie").displayName)
    assertEquals("É", studentIdentity("élodie").initials)
    // Una lettera con l'accento a parte (e + ◌́) e' un grafema solo.
    assertEquals("ÉL", studentIdentity("émile", "LEROY").initials)
  }

  @Test
  fun `il colore dipende dalla persona, non da come e' scritta`() {
    val a = studentIdentity("ALESSIO", "PAMPALONI")
    assertEquals("alessio pampaloni", a.avatarKey)
    assertEquals(a.avatarKey, studentIdentity(" alessio ", "Pampaloni").avatarKey)
    assertNotEquals(a.avatarKey, studentIdentity("ALESSIO").avatarKey)
  }

  @Test
  fun `l'avatar dell'engine disegna esattamente le iniziali scelte`() {
    val cases = listOf(
      studentIdentity("ALESSIO", "PAMPALONI"),
      studentIdentity("MARIA GRAZIA", "DE LUCA"),
      studentIdentity("ALESSIO"),
      studentIdentity("NICCOLÒ", "ÈRBA"),
      studentIdentity("ANNA-MARIA", "D'ANGELO"),
      studentIdentity(""),
    )
    for (identity in cases) {
      assertEquals(identity.displayName, identity.initials, fluidMonogram(identity.avatarName))
    }
  }
}
