package org.opensanum.anatomy3d

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import org.opensanum.domain.anatomy.AnatomicalNode
import org.opensanum.domain.anatomy.Laterality

data class CameraPose(
    val yawDeg: Float,
    val pitchDeg: Float,
    val distance: Float,
    val targetX: Float,
    val targetY: Float,
    val targetZ: Float,
)

data class Vec3(val x: Float, val y: Float, val z: Float)

enum class FacingOrientation {
    ANTERIOR,
    POSTERIOR,
}

/**
 * Pure-math spherical orbital camera controller with critically-damped smoothing,
 * anatomical Right (-X) / Left (+X) mirroring, and 3D-to-2D screen projection.
 */
class OrbitalCameraController {

    companion object {
        val OVERVIEW_POSE = CameraPose(
            yawDeg = 0f,
            pitchDeg = 4f,
            distance = 2.65f,
            targetX = 0f,
            targetY = 0.88f,
            targetZ = 0f,
        )
        const val MIN_DISTANCE = 0.34f
        const val MAX_DISTANCE = 3.40f
        const val MIN_PITCH_DEG = -45f
        const val MAX_PITCH_DEG = 55f
        const val FOV_DEG = 42f
    }

    var current: CameraPose = OVERVIEW_POSE
        private set
    var target: CameraPose = OVERVIEW_POSE
        private set

    fun orbit(deltaYawDeg: Float, deltaPitchDeg: Float) {
        val nextYaw = normalizeAngleDeg(target.yawDeg + deltaYawDeg)
        val nextPitch = (target.pitchDeg + deltaPitchDeg).coerceIn(MIN_PITCH_DEG, MAX_PITCH_DEG)
        target = target.copy(yawDeg = nextYaw, pitchDeg = nextPitch)
        // Immediate response during touch drag
        current = current.copy(yawDeg = nextYaw, pitchDeg = nextPitch)
    }

    fun zoom(scaleFactor: Float) {
        if (scaleFactor <= 0.01f) return
        val nextDist = (target.distance / scaleFactor).coerceIn(MIN_DISTANCE, MAX_DISTANCE)
        target = target.copy(distance = nextDist)
        current = current.copy(distance = nextDist)
    }

    fun toggleAnteriorPosterior(reducedMotion: Boolean = false) {
        val nextYaw = if (facingOrientation() == FacingOrientation.ANTERIOR) 180f else 0f
        target = target.copy(yawDeg = nextYaw, pitchDeg = 6f)
        if (reducedMotion) {
            current = target
        }
    }

    fun focusOn(node: AnatomicalNode, laterality: Laterality, reducedMotion: Boolean = false) {
        val p = node.cameraPreset
        val absX = abs(p.targetX)
        val targetX = when (laterality) {
            Laterality.RIGHT -> -absX
            Laterality.LEFT -> absX
            Laterality.BILATERAL -> 0f
            Laterality.NOT_APPLICABLE -> p.targetX
        }
        val yaw = when {
            laterality == Laterality.RIGHT -> -abs(p.yawDeg)
            laterality == Laterality.LEFT -> abs(p.yawDeg)
            laterality == Laterality.BILATERAL -> 0f
            else -> p.yawDeg
        }
        val dist = if (laterality == Laterality.BILATERAL) {
            (p.distance * 1.35f).coerceIn(MIN_DISTANCE, MAX_DISTANCE)
        } else {
            p.distance.coerceIn(MIN_DISTANCE, MAX_DISTANCE)
        }
        target = CameraPose(
            yawDeg = normalizeAngleDeg(yaw),
            pitchDeg = p.pitchDeg.coerceIn(MIN_PITCH_DEG, MAX_PITCH_DEG),
            distance = dist,
            targetX = targetX,
            targetY = p.targetY,
            targetZ = p.targetZ,
        )
        if (reducedMotion) {
            current = target
        }
    }

    fun resetToOverview(reducedMotion: Boolean = false) {
        target = OVERVIEW_POSE
        if (reducedMotion) {
            current = OVERVIEW_POSE
        }
    }

    /**
     * Advances smooth exponential damping toward [target].
     * Returns true if still animating (renderer should stay dirty), false once settled.
     */
    fun step(dtSeconds: Float): Boolean {
        val dt = dtSeconds.coerceIn(0.001f, 0.05f)
        val alpha = 1f - exp(-10f * dt)

        val dYaw = shortestAngleDeltaDeg(current.yawDeg, target.yawDeg)
        val dPitch = target.pitchDeg - current.pitchDeg
        val dDist = target.distance - current.distance
        val dX = target.targetX - current.targetX
        val dY = target.targetY - current.targetY
        val dZ = target.targetZ - current.targetZ

        val settled = abs(dYaw) < 0.08f &&
            abs(dPitch) < 0.08f &&
            abs(dDist) < 0.002f &&
            abs(dX) < 0.001f &&
            abs(dY) < 0.001f &&
            abs(dZ) < 0.001f

        if (settled) {
            current = target
            return false
        }

        current = CameraPose(
            yawDeg = normalizeAngleDeg(current.yawDeg + dYaw * alpha),
            pitchDeg = current.pitchDeg + dPitch * alpha,
            distance = current.distance + dDist * alpha,
            targetX = current.targetX + dX * alpha,
            targetY = current.targetY + dY * alpha,
            targetZ = current.targetZ + dZ * alpha,
        )
        return true
    }

    fun eyePosition(pose: CameraPose = current): Vec3 {
        val yawRad = pose.yawDeg * (PI.toFloat() / 180f)
        val pitchRad = pose.pitchDeg * (PI.toFloat() / 180f)
        val cosPitch = cos(pitchRad)
        val x = pose.targetX + pose.distance * cosPitch * sin(yawRad)
        val y = pose.targetY + pose.distance * sin(pitchRad)
        val z = pose.targetZ + pose.distance * cosPitch * cos(yawRad)
        return Vec3(x, y, z)
    }

    fun facingOrientation(): FacingOrientation {
        val norm = abs(normalizeAngleDeg(current.yawDeg))
        return if (norm <= 90f) FacingOrientation.ANTERIOR else FacingOrientation.POSTERIOR
    }

    /**
     * Projects a 3D world point onto 2D viewport pixel coordinates (origin top-left).
     * Returns null if behind the camera.
     */
    fun projectWorldToScreen(
        worldX: Float,
        worldY: Float,
        worldZ: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        fovDeg: Float = FOV_DEG,
    ): Pair<Float, Float>? {
        if (viewportWidth <= 1f || viewportHeight <= 1f) return null
        val eye = eyePosition(current)
        val forward = normalize(
            Vec3(
                current.targetX - eye.x,
                current.targetY - eye.y,
                current.targetZ - eye.z,
            ),
        )
        val worldUp = Vec3(0f, 1f, 0f)
        val right = normalize(cross(forward, worldUp))
        val up = cross(right, forward)

        val rel = Vec3(worldX - eye.x, worldY - eye.y, worldZ - eye.z)
        val camX = dot(rel, right)
        val camY = dot(rel, up)
        val camZ = dot(rel, forward) // > 0 in front of camera

        if (camZ <= 0.05f) return null

        val tanHalfFov = tan((fovDeg * 0.5f) * (PI.toFloat() / 180f))
        val aspect = viewportWidth / viewportHeight
        val ndcX = (camX / (camZ * tanHalfFov * aspect))
        val ndcY = (camY / (camZ * tanHalfFov))

        val sx = (ndcX * 0.5f + 0.5f) * viewportWidth
        val sy = (0.5f - ndcY * 0.5f) * viewportHeight
        return sx to sy
    }

    private fun normalizeAngleDeg(deg: Float): Float {
        var a = deg % 360f
        if (a > 180f) a -= 360f
        if (a < -180f) a += 360f
        return a
    }

    private fun shortestAngleDeltaDeg(from: Float, to: Float): Float {
        return normalizeAngleDeg(to - from)
    }

    private fun dot(a: Vec3, b: Vec3): Float = a.x * b.x + a.y * b.y + a.z * b.z

    private fun cross(a: Vec3, b: Vec3): Vec3 = Vec3(
        a.y * b.z - a.z * b.y,
        a.z * b.x - a.x * b.z,
        a.x * b.y - a.y * b.x,
    )

    private fun normalize(v: Vec3): Vec3 {
        val len = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
        return if (len < 1e-6f) Vec3(0f, 0f, 1f) else Vec3(v.x / len, v.y / len, v.z / len)
    }
}
