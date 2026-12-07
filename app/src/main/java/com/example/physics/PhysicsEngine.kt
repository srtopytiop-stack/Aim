package com.example.physics

import com.example.model.DetectedBall
import com.example.model.PhysicsParameters
import com.example.model.PocketLocation
import com.example.model.PocketPrediction
import com.example.model.SegmentKind
import com.example.model.SpinParameters
import com.example.model.TrajectoryPlan
import com.example.model.TrajectorySegment
import com.example.model.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure 2D billiards physics engine operating strictly in normalized table coordinates [0..1, 0..1]
 * using isotropic aspect-ratio scaling internally so collision normals, 90-degree tangent lines,
 * cushion reflections, momentum transfer, restitution, friction, and spin remain geometrically exact.
 */
class PhysicsEngine {

  data class CushionHit(
    val distanceIso: Float,
    val pointNorm: Vec2,
    val normalIso: Vec2,
  )

  data class BallCollisionHit(
    val distanceIso: Float,
    val ghostCenterNorm: Vec2,
    val impactPointNorm: Vec2,
    val targetBall: DetectedBall,
    val normalIso: Vec2,
  )

  fun toIso(norm: Vec2, aspectRatio: Float): Vec2 = Vec2(norm.x * aspectRatio, norm.y)

  fun toNorm(iso: Vec2, aspectRatio: Float): Vec2 = Vec2(iso.x / aspectRatio, iso.y)

  /**
   * Finds the earliest cushion impact for a ball of radius [ballRadiusIso] moving along unit
   * isotropic direction [dirIso] starting at [originNorm].
   */
  fun findCushionHit(
    originNorm: Vec2,
    dirIso: Vec2,
    ballRadiusIso: Float,
    aspectRatio: Float,
  ): CushionHit {
    val originIso = toIso(originNorm, aspectRatio)
    val minX = ballRadiusIso
    val maxX = aspectRatio - ballRadiusIso
    val minY = ballRadiusIso
    val maxY = 1.0f - ballRadiusIso

    var bestDist = Float.MAX_VALUE
    var bestNormal = Vec2(0f, 1f)

    if (dirIso.x > 1e-6f) {
      val t = (maxX - originIso.x) / dirIso.x
      if (t > 1e-5f && t < bestDist) {
        bestDist = t
        bestNormal = Vec2(-1f, 0f)
      }
    } else if (dirIso.x < -1e-6f) {
      val t = (minX - originIso.x) / dirIso.x
      if (t > 1e-5f && t < bestDist) {
        bestDist = t
        bestNormal = Vec2(1f, 0f)
      }
    }

    if (dirIso.y > 1e-6f) {
      val t = (maxY - originIso.y) / dirIso.y
      if (t > 1e-5f && t < bestDist) {
        bestDist = t
        bestNormal = Vec2(0f, -1f)
      }
    } else if (dirIso.y < -1e-6f) {
      val t = (minY - originIso.y) / dirIso.y
      if (t > 1e-5f && t < bestDist) {
        bestDist = t
        bestNormal = Vec2(0f, 1f)
      }
    }

    if (bestDist == Float.MAX_VALUE) bestDist = 0.05f
    val hitIso = originIso + dirIso * bestDist
    val clampedIso = Vec2(hitIso.x.coerceIn(minX, maxX), hitIso.y.coerceIn(minY, maxY))
    return CushionHit(
      distanceIso = bestDist,
      pointNorm = toNorm(clampedIso, aspectRatio),
      normalIso = bestNormal,
    )
  }

  /**
   * Swept circle-circle collision test in isotropic table coordinates.
   */
  fun findFirstBallCollision(
    cueOriginNorm: Vec2,
    dirIso: Vec2,
    cueBallId: Int,
    balls: List<DetectedBall>,
    ballRadiusIso: Float,
    aspectRatio: Float,
  ): BallCollisionHit? {
    val originIso = toIso(cueOriginNorm, aspectRatio)
    val combinedRadius = ballRadiusIso * 2.0f
    val combinedRadiusSq = combinedRadius * combinedRadius

    var closestHit: BallCollisionHit? = null
    var minDist = Float.MAX_VALUE

    for (ball in balls) {
      if (ball.id == cueBallId) continue
      val targetIso = toIso(ball.centerNorm, aspectRatio)
      val toTarget = targetIso - originIso
      val proj = toTarget.dot(dirIso)
      if (proj <= 0f) continue

      val perpSq = toTarget.lengthSq() - proj * proj
      if (perpSq >= combinedRadiusSq) continue

      val thc = sqrt((combinedRadiusSq - perpSq).coerceAtLeast(0f))
      val dist = proj - thc
      if (dist > 1e-5f && dist < minDist) {
        minDist = dist
        val ghostIso = originIso + dirIso * dist
        val lineOfCenters = (targetIso - ghostIso).normalized()
        val impactIso = ghostIso + lineOfCenters * ballRadiusIso
        closestHit =
          BallCollisionHit(
            distanceIso = dist,
            ghostCenterNorm = toNorm(ghostIso, aspectRatio),
            impactPointNorm = toNorm(impactIso, aspectRatio),
            targetBall = ball,
            normalIso = lineOfCenters,
          )
      }
    }
    return closestHit
  }

  /**
   * Computes post-impact velocities (unit-scaled relative to pre-impact speed = 1.0) in isotropic
   * table space using elastic/inelastic momentum transfer, restitution, throw, and follow/draw spin.
   */
  fun computeCollisionVelocities(
    cueDirIso: Vec2,
    impactNormalIso: Vec2,
    restitution: Float,
    spin: SpinParameters,
    applyEmpiricalEffects: Boolean,
  ): Pair<Vec2, Vec2> {
    val n = impactNormalIso.normalized()
    val cosTheta = cueDirIso.dot(n).coerceIn(0f, 1f)

    // Object ball momentum transfer along line of centers (+ subtle collision-induced throw)
    val objSpeed = ((1f + restitution) * 0.5f) * cosTheta
    val throwAngleRad =
      if (applyEmpiricalEffects) {
        val tangentSign = if (cueDirIso.cross(n) >= 0f) 1f else -1f
        (-spin.english * 0.048f + tangentSign * 0.015f)
      } else {
        0f
      }
    val objVel = n.rotated(throwAngleRad) * objSpeed

    // Cue ball post-impact velocity: v_cue' = v_cue - ((1+e)/2)*(v_cue · n)*n
    val normalImpulse = ((1f + restitution) * 0.5f) * cosTheta
    var cuePost = cueDirIso - n * normalImpulse

    if (applyEmpiricalEffects && abs(spin.followDraw) > 0.01f) {
      // Positive followDraw bends cue ball toward impact normal (follow); negative pulls back (draw)
      val followComponent = n * (spin.followDraw * 0.42f * (1f - cosTheta * 0.25f))
      cuePost += followComponent
    }
    if (applyEmpiricalEffects && abs(spin.english) > 0.01f) {
      cuePost = cuePost.rotated(spin.english * 0.035f)
    }

    return cuePost to objVel
  }

  /**
   * Computes cushion reflection vector with cushion restitution and side-spin deflection.
   */
  fun reflectOffCushion(
    incomingVelIso: Vec2,
    cushionNormalIso: Vec2,
    cushionRestitution: Float,
    englishSpin: Float,
    applyEmpiricalEffects: Boolean,
  ): Vec2 {
    val n = cushionNormalIso.normalized()
    val vn = incomingVelIso.dot(n)
    val vt = incomingVelIso - n * vn
    var reflected = vt - n * (vn * cushionRestitution)
    if (applyEmpiricalEffects && abs(englishSpin) > 0.01f) {
      val spinDeflection = (n.x * 0f + if (abs(n.y) > 0.5f) -n.y else n.x)
      val angleShift = englishSpin * 0.14f * (if (spinDeflection >= 0f) 1f else -1f)
      reflected = reflected.rotated(angleShift)
    }
    return reflected
  }

  /**
   * Attenuates remaining travel budget after distance [distanceIso] under cloth friction.
   */
  fun attenuateSpeed(speed: Float, distanceIso: Float, clothFriction: Float): Float {
    val nextSq = speed * speed - 2f * clothFriction * distanceIso
    return if (nextSq > 0f) sqrt(nextSq) else 0f
  }
}

/**
 * Calculates full multi-segment cue-ball and object-ball trajectories, ghost ball collision points,
 * cushion rebounds, and pocket-entry predictions in normalized [0..1, 0..1] table space.
 */
class TrajectoryEngine(
  private val physics: PhysicsEngine = PhysicsEngine(),
) {

  fun computeTrajectory(
    cueBall: DetectedBall,
    aimDirectionIso: Vec2,
    balls: List<DetectedBall>,
    pockets: List<PocketLocation>,
    params: PhysicsParameters,
  ): TrajectoryPlan {
    val calibrated =
      simulatePlan(
        cueBall = cueBall,
        aimDirectionIso = aimDirectionIso.normalized(),
        balls = balls,
        pockets = pockets,
        params = params,
        applyEmpiricalEffects = true,
        isIdealPass = false,
      )

    val idealSegments =
      if (params.showIdealComparison) {
        val idealParams =
          params.copy(
            ballRestitution = 1.0f,
            cushionRestitution = 1.0f,
            clothFriction = 0.0f,
            spin = SpinParameters(0f, 0f),
          )
        simulatePlan(
          cueBall = cueBall,
          aimDirectionIso = aimDirectionIso.normalized(),
          balls = balls,
          pockets = pockets,
          params = idealParams,
          applyEmpiricalEffects = false,
          isIdealPass = true,
        ).segments.map { it.copy(kind = SegmentKind.IDEAL_COMPARISON) }
      } else {
        emptyList()
      }

    return calibrated.copy(idealSegments = idealSegments)
  }

  private fun simulatePlan(
    cueBall: DetectedBall,
    aimDirectionIso: Vec2,
    balls: List<DetectedBall>,
    pockets: List<PocketLocation>,
    params: PhysicsParameters,
    applyEmpiricalEffects: Boolean,
    isIdealPass: Boolean,
  ): TrajectoryPlan {
    val segments = mutableListOf<TrajectorySegment>()
    val aspect = params.tableAspectRatio
    val radiusIso = params.ballRadiusNormY

    var currentOrigin = cueBall.centerNorm
    var currentDir = aimDirectionIso
    var currentSpeed = 1.0f
    var ghostCenter: Vec2? = null
    var impactPoint: Vec2? = null
    var targetBall: DetectedBall? = null
    var pocketPrediction: PocketPrediction? = null
    var cutAngleDeg: Float? = null

    for (bounce in 0..params.maxCueBounces) {
      if (currentSpeed < 0.08f) break
      val ballHit =
        physics.findFirstBallCollision(
          cueOriginNorm = currentOrigin,
          dirIso = currentDir,
          cueBallId = cueBall.id,
          balls = balls,
          ballRadiusIso = radiusIso,
          aspectRatio = aspect,
        )
      val cushionHit =
        physics.findCushionHit(
          originNorm = currentOrigin,
          dirIso = currentDir,
          ballRadiusIso = radiusIso,
          aspectRatio = aspect,
        )

      if (ballHit != null && ballHit.distanceIso < cushionHit.distanceIso) {
        segments.add(
          TrajectorySegment(
            start = currentOrigin,
            end = ballHit.ghostCenterNorm,
            kind = SegmentKind.CUE_PRE_IMPACT,
            bounceIndex = bounce,
          )
        )
        ghostCenter = ballHit.ghostCenterNorm
        impactPoint = ballHit.impactPointNorm
        targetBall = ballHit.targetBall
        val cosCut = currentDir.dot(ballHit.normalIso).coerceIn(-1f, 1f)
        cutAngleDeg = Math.toDegrees(acos(cosCut).toDouble()).toFloat()

        val speedAtImpact =
          if (applyEmpiricalEffects) {
            physics.attenuateSpeed(currentSpeed, ballHit.distanceIso, params.clothFriction)
          } else {
            currentSpeed
          }

        val (cuePostVel, objVel) =
          physics.computeCollisionVelocities(
            cueDirIso = currentDir,
            impactNormalIso = ballHit.normalIso,
            restitution = params.ballRestitution,
            spin = params.spin,
            applyEmpiricalEffects = applyEmpiricalEffects,
          )

        // Trace cue ball post-impact path (with optional 1 cushion rebound)
        if (cuePostVel.length() > 0.08f && speedAtImpact > 0.1f) {
          val cuePostDir = cuePostVel.normalized()
          val postCushion =
            physics.findCushionHit(ballHit.ghostCenterNorm, cuePostDir, radiusIso, aspect)
          val maxPostIso =
            if (applyEmpiricalEffects) (cuePostVel.length() * 0.55f).coerceAtMost(postCushion.distanceIso)
            else min(0.45f, postCushion.distanceIso)
          val postEndIso = physics.toIso(ballHit.ghostCenterNorm, aspect) + cuePostDir * maxPostIso
          segments.add(
            TrajectorySegment(
              start = ballHit.ghostCenterNorm,
              end = physics.toNorm(postEndIso, aspect),
              kind = SegmentKind.CUE_POST_IMPACT,
              bounceIndex = 0,
            )
          )
        }

        // Trace object ball primary + rebound path & check pocket entry
        if (objVel.length() > 0.05f) {
          val (objSegs, pot) =
            traceObjectBall(
              startNorm = ballHit.targetBall.centerNorm,
              initialVelIso = objVel * speedAtImpact,
              pockets = pockets,
              params = params,
              applyEmpiricalEffects = applyEmpiricalEffects,
            )
          segments.addAll(objSegs)
          pocketPrediction = pot
        }
        break
      } else {
        // Check if cue ball itself heads straight into a pocket before cushion bounce
        val scratchPocket = findPocketAlongSegment(currentOrigin, cushionHit.pointNorm, pockets, aspect)
        val endPt = scratchPocket?.entryPoint ?: cushionHit.pointNorm
        segments.add(
          TrajectorySegment(
            start = currentOrigin,
            end = endPt,
            kind = SegmentKind.CUE_PRE_IMPACT,
            bounceIndex = bounce,
          )
        )
        if (scratchPocket != null) break

        currentSpeed =
          if (applyEmpiricalEffects) {
            physics.attenuateSpeed(currentSpeed, cushionHit.distanceIso, params.clothFriction)
          } else {
            currentSpeed
          }
        val reflected =
          physics.reflectOffCushion(
            incomingVelIso = currentDir * currentSpeed,
            cushionNormalIso = cushionHit.normalIso,
            cushionRestitution = params.cushionRestitution,
            englishSpin = params.spin.english,
            applyEmpiricalEffects = applyEmpiricalEffects,
          )
        currentOrigin = cushionHit.pointNorm
        currentDir = reflected.normalized()
        currentSpeed = reflected.length()
      }
    }

    return TrajectoryPlan(
      segments = segments,
      idealSegments = emptyList(),
      ghostBallCenter = ghostCenter,
      impactPoint = impactPoint,
      targetBall = targetBall,
      pocketPrediction = pocketPrediction,
      cutAngleDeg = cutAngleDeg,
    )
  }

  private fun traceObjectBall(
    startNorm: Vec2,
    initialVelIso: Vec2,
    pockets: List<PocketLocation>,
    params: PhysicsParameters,
    applyEmpiricalEffects: Boolean,
  ): Pair<List<TrajectorySegment>, PocketPrediction?> {
    val segs = mutableListOf<TrajectorySegment>()
    val aspect = params.tableAspectRatio
    val radiusIso = params.ballRadiusNormY

    var origin = startNorm
    var vel = initialVelIso
    var pocketHit: PocketPrediction? = null

    for (bounce in 0..params.maxObjectBounces) {
      val speed = vel.length()
      if (speed < 0.08f) break
      val dir = vel.normalized()
      val cushion = physics.findCushionHit(origin, dir, radiusIso, aspect)

      val pot = findPocketAlongSegment(origin, cushion.pointNorm, pockets, aspect)
      if (pot != null) {
        segs.add(
          TrajectorySegment(
            start = origin,
            end = pot.entryPoint,
            kind = if (bounce == 0) SegmentKind.OBJECT_PRIMARY else SegmentKind.OBJECT_REBOUND,
            bounceIndex = bounce,
          )
        )
        pocketHit = pot
        break
      }

      segs.add(
        TrajectorySegment(
          start = origin,
          end = cushion.pointNorm,
          kind = if (bounce == 0) SegmentKind.OBJECT_PRIMARY else SegmentKind.OBJECT_REBOUND,
          bounceIndex = bounce,
        )
      )

      val nextSpeed =
        if (applyEmpiricalEffects) {
          physics.attenuateSpeed(speed, cushion.distanceIso, params.clothFriction)
        } else {
          speed
        }
      origin = cushion.pointNorm
      vel =
        physics.reflectOffCushion(
          incomingVelIso = dir * nextSpeed,
          cushionNormalIso = cushion.normalIso,
          cushionRestitution = params.cushionRestitution,
          englishSpin = 0f,
          applyEmpiricalEffects = applyEmpiricalEffects,
        )
    }

    return segs to pocketHit
  }

  fun findPocketAlongSegment(
    startNorm: Vec2,
    endNorm: Vec2,
    pockets: List<PocketLocation>,
    aspectRatio: Float,
  ): PocketPrediction? {
    val a = physics.toIso(startNorm, aspectRatio)
    val b = physics.toIso(endNorm, aspectRatio)
    val ab = b - a
    val abLenSq = ab.lengthSq().coerceAtLeast(1e-7f)

    var bestPocket: PocketPrediction? = null
    var bestT = Float.MAX_VALUE

    for (pocket in pockets) {
      val pIso = physics.toIso(pocket.position, aspectRatio)
      val t = ((pIso - a).dot(ab) / abLenSq).coerceIn(0f, 1f)
      val closest = a + ab * t
      val dist = closest.distanceTo(pIso)
      val threshold = pocket.captureRadius * 1.45f
      if (dist <= threshold && t > 0.02f && t < bestT) {
        bestT = t
        val alignmentConf = (1f - (dist / threshold) * 0.55f).coerceIn(0.42f, 0.99f)
        bestPocket =
          PocketPrediction(
            pocketId = pocket.id,
            pocketNameKey = pocket.nameKey,
            entryPoint = pocket.position,
            confidence = alignmentConf,
          )
      }
    }
    return bestPocket
  }
}
