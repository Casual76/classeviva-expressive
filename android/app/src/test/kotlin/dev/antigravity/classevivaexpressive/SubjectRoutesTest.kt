package dev.antigravity.classevivaexpressive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SubjectRoutesTest {
  @Test fun subjectRouteEncodesTheKeyAsOneSegment() {
    assertEquals("subject/matematica", subjectRoute("matematica"))
    assertEquals("subject/storia%20dell%27arte", subjectRoute("storia dell'arte"))
    assertEquals("subject/latino%2Fgreco%20%2B%20%C3%A8", subjectRoute("latino/greco + è"))
  }

  @Test fun subjectAndAnalyticsAreChildPagesThatHideTheTabBar() {
    assertEquals("subject", normalizeRoute(SubjectRouteName))
    assertEquals("analytics", normalizeRoute(AnalyticsRouteName))
    assertFalse(normalizeRoute(SubjectRouteName) in topLevelRoutes)
    assertFalse(AnalyticsRouteName in topLevelRoutes)
    // Nessun passo laterale da o verso una pagina figlia: valgono le regole delle pagine.
    assertEquals(0, peerDirection("more", normalizeRoute(AnalyticsRouteName)))
    assertEquals(0, peerDirection(normalizeRoute(SubjectRouteName), "grades"))
  }

  @Test fun ariaReadsGradesContextOnSubjectAndAnalyticsAndLeavesOtherRoutesAlone() {
    assertEquals("grades", ariaContextRoute(SubjectRouteName))
    assertEquals("grades", ariaContextRoute(AnalyticsRouteName))
    assertEquals("professor-detail/{teacherName}", ariaContextRoute("professor-detail/{teacherName}"))
    assertEquals("communications?tab={tab}", ariaContextRoute("communications?tab={tab}"))
    assertEquals(null, ariaContextRoute(null))
  }
}
