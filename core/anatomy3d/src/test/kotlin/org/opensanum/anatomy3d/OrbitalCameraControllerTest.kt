package org.opensanum.anatomy3d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opensanum.domain.anatomy.DefaultAnatomicalTaxonomy
import org.opensanum.domain.anatomy.Laterality
import org.opensanum.domain.common.AnatomicalNodeId

class OrbitalCameraControllerTest {

    @Test
    fun `camera focuses on paired right and left shoulders with mirrored X and settles smoothly`() {
        val controller = OrbitalCameraController()
        val shoulder = DefaultAnatomicalTaxonomy.get(AnatomicalNodeId("shoulder"))!!

        controller.focusOn(shoulder, Laterality.RIGHT, reducedMotion = false)
        assertTrue("Right shoulder targetX must be negative (-X)", controller.target.targetX < 0f)
        assertTrue("Right shoulder yaw should be negative", controller.target.yawDeg < 0f)

        var stillMoving = false
        repeat(120) {
            stillMoving = controller.step(0.016f)
        }
        assertFalse("Camera should settle after ~2s of damping", stillMoving)
        assertEquals(controller.target.targetX, controller.current.targetX, 0.01f)

        controller.focusOn(shoulder, Laterality.LEFT, reducedMotion = true)
        assertTrue("Left shoulder targetX must be positive (+X)", controller.current.targetX > 0f)
        assertTrue("Left shoulder yaw should be positive", controller.current.yawDeg > 0f)
    }

    @Test
    fun `orientation flips between Anterior and Posterior and projects world coordinates`() {
        val controller = OrbitalCameraController()
        assertEquals(FacingOrientation.ANTERIOR, controller.facingOrientation())

        controller.toggleAnteriorPosterior(reducedMotion = true)
        assertEquals(FacingOrientation.POSTERIOR, controller.facingOrientation())

        controller.resetToOverview(reducedMotion = true)
        val screenCenter = controller.projectWorldToScreen(0f, 0.88f, 0f, 1080f, 1920f)
        assertNotNull(screenCenter)
        assertEquals(540f, screenCenter!!.first, 2f)
        assertEquals(960f, screenCenter.second, 2f)
    }
}
