package com.tagplay.ui.simple

import android.app.Activity
import com.tagplay.domain.config.ParentalGateType
import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import java.security.MessageDigest
import kotlin.random.Random

data class MathChallenge(
    val left: Int,
    val right: Int,
    val operatorSymbol: String,
    val expectedAnswer: Int,
) {
    val prompt: String
        get() = "$left $operatorSymbol $right = ?"
}

/**
 * Local salted SHA-256 PIN hashing and Parental Gate verification engine.
 * NEVER stores or logs plaintext PINs.
 */
object ParentalGateEngine {
    const val HOLD_DURATION_MS = 3_000L
    private const val PIN_SALT = "tagplay-local-parental-gate-v1:"
    private const val PIN_LENGTH = 4
    private const val ADD_MIN = 11
    private const val ADD_MAX = 29
    private const val MUL_MIN = 4
    private const val MUL_MAX = 9

    fun generateMathChallenge(random: Random = Random.Default): MathChallenge =
        if (random.nextBoolean()) {
            val a = random.nextInt(ADD_MIN, ADD_MAX + 1)
            val b = random.nextInt(MUL_MIN, ADD_MIN)
            MathChallenge(left = a, right = b, operatorSymbol = "+", expectedAnswer = a + b)
        } else {
            val a = random.nextInt(MUL_MIN, MUL_MAX + 1)
            val b = random.nextInt(MUL_MIN, MUL_MAX + 1)
            MathChallenge(left = a, right = b, operatorSymbol = "×", expectedAnswer = a * b)
        }

    fun verifyMathAnswer(
        challenge: MathChallenge,
        input: String,
    ): DomainResult<Unit> {
        val parsed = input.trim().toIntOrNull()
        return if (parsed == challenge.expectedAnswer) {
            Result.Ok(Unit)
        } else {
            Result.Err(
                TagPlayError.of(TagPlayErrorCode.ERR_PARENTAL_GATE_FAILED, "Math challenge answer mismatch"),
            )
        }
    }

    fun hashPin(pin: String): DomainResult<String> {
        val cleaned = pin.trim()
        if (cleaned.length != PIN_LENGTH || !cleaned.all { it.isDigit() }) {
            return Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE,
                    "Parental PIN must be exactly $PIN_LENGTH digits",
                ),
            )
        }
        val digest =
            MessageDigest
                .getInstance("SHA-256")
                .digest("$PIN_SALT$cleaned".toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString(separator = "") { "%02x".format(it) }
        return Result.Ok(hex)
    }

    fun verifyPin(
        pin: String,
        storedHash: String?,
    ): DomainResult<Unit> {
        if (storedHash.isNullOrBlank()) {
            return Result.Err(
                TagPlayError.of(TagPlayErrorCode.ERR_PARENTAL_GATE_FAILED, "No parental PIN configured"),
            )
        }
        val candidate =
            when (val hashed = hashPin(pin)) {
                is Result.Ok -> hashed.value

                is Result.Err -> return Result.Err(
                    TagPlayError.of(TagPlayErrorCode.ERR_PARENTAL_GATE_FAILED, "Invalid PIN format"),
                )
            }
        val matches =
            MessageDigest.isEqual(
                candidate.toByteArray(Charsets.UTF_8),
                storedHash.trim().lowercase().toByteArray(Charsets.UTF_8),
            )
        return if (matches) {
            Result.Ok(Unit)
        } else {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_PARENTAL_GATE_FAILED, "PIN mismatch"))
        }
    }

    fun verifyHoldDuration(heldMs: Long): DomainResult<Unit> =
        if (heldMs >= HOLD_DURATION_MS) {
            Result.Ok(Unit)
        } else {
            Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_PARENTAL_GATE_FAILED,
                    "Hold duration $heldMs ms < $HOLD_DURATION_MS ms",
                ),
            )
        }

    fun requiresChallenge(type: ParentalGateType): Boolean = type != ParentalGateType.NONE
}

/**
 * Optional Android Screen Pinning (startLockTask / stopLockTask) wrapper for Kids Mode.
 */
object ScreenPinningHelper {
    fun startScreenPinning(activity: Activity): DomainResult<Unit> =
        try {
            activity.startLockTask()
            Result.Ok(Unit)
        } catch (ex: SecurityException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_PARENTAL_GATE_FAILED, ex.message))
        } catch (ex: IllegalStateException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_PARENTAL_GATE_FAILED, ex.message))
        }

    fun stopScreenPinning(activity: Activity): DomainResult<Unit> =
        try {
            activity.stopLockTask()
            Result.Ok(Unit)
        } catch (ex: SecurityException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_PARENTAL_GATE_FAILED, ex.message))
        } catch (ex: IllegalStateException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_PARENTAL_GATE_FAILED, ex.message))
        }
}
