package dev.omakasekim.silica

import kotlin.math.abs

/**
 * Classification of a finite pattern's long-term behavior under a life-like rule.
 */
sealed class PatternOutcome {
    /** The pattern vanished completely at [generation]. */
    data class Extinct(val generation: Int) : PatternOutcome()

    /** The pattern settled into an unchanging configuration at [onset] with [population] live cells. */
    data class StillLife(val onset: Int, val population: Int) : PatternOutcome()

    /** The pattern repeats in place every [period] generations starting at [onset]. */
    data class Oscillator(val onset: Int, val period: Int, val population: Int) : PatternOutcome()

    /**
     * The pattern repeats every [period] generations starting at [onset], translated by
     * `([dx], [dy])` cells per period.
     */
    data class Spaceship(
        val onset: Int,
        val period: Int,
        val dx: Long,
        val dy: Long,
        val population: Int,
    ) : PatternOutcome() {
        /** Reduced velocity such as `c/4 diagonal`, `c/2 orthogonal` or `(2,1)c/6 oblique`. */
        val velocity: String
            get() = formatVelocity(dx, dy, period)
    }

    /** The pattern did not become extinct or strictly periodic within [generations] steps. */
    data class Unsettled(val generations: Int, val population: Long, val boundingBox: Bounds?) : PatternOutcome()
}

/** Result of classifying a pattern under [rule]. */
data class Classification(val rule: Rule, val outcome: PatternOutcome)

/**
 * Exact, translation-invariant pattern dynamics classifier backed by [HashLife].
 *
 * Stepping on [HashLife]'s unbounded plane ensures moving spaceships never collide with a grid
 * boundary. Only a hash and the position of each generation are kept, so long runs need little
 * memory, and every match is confirmed by comparing the exact cells, so a hash collision can never
 * be mistaken for a repetition.
 */
object PatternClassifier {
    const val DEFAULT_MAX_GENERATIONS: Int = 2_000
    const val DEFAULT_MAX_CELLS: Int = 50_000

    /** Compacting the memo table at this size keeps a long run from filling the heap. */
    private const val MAX_NODES = 2_000_000

    /** Where a generation's pattern was, and the hash of its shape. The cells are not kept. */
    private class Snapshot(val generation: Int, val minX: Long, val minY: Long)

    /** Live cells relative to the corner of their bounding box, in row-major order. */
    private class Shape(val minX: Long, val minY: Long, val cells: LongArray) {
        val hash: Long
            get() = cells.fold(cells.size.toLong()) { h, c ->
                val z = (h xor c) * -0x61c8864680b583ebL
                z xor (z ushr 32)
            }
    }

    /** The current pattern, or null if it has too many cells or spread too far to be compared. */
    private fun shapeOf(life: HashLife, maxCells: Int): Shape? {
        if (life.population > maxCells) return null
        val box = life.boundingBox() ?: return null
        if (!fitsInLong(box) || box.width.bitLength() > 31 || box.height.bitLength() > 31) return null
        val minX = box.minX.longValueExact()
        val minY = box.minY.longValueExact()
        val live = life.cells(maxCells)
        val packed = LongArray(live.size) { i ->
            val (x, y) = live[i]
            ((y - minY) shl 32) or (x - minX)
        }
        return Shape(minX, minY, packed)
    }

    private fun load(cells: Collection<Pair<Int, Int>>, rule: Rule): HashLife {
        val life = HashLife(rule)
        for ((x, y) in cells) life[x.toLong(), y.toLong()] = true
        return life
    }

    /**
     * Classifies [cells] under [rule] by stepping up to [maxGenerations] generations.
     *
     * Rejects `B0` rules (which [HashLife] cannot represent on an unbounded plane), negative
     * [maxGenerations], and non-positive [maxCells].
     */
    @JvmOverloads
    fun classify(
        cells: Collection<Pair<Int, Int>>,
        rule: Rule = Rule.CONWAY,
        maxGenerations: Int = DEFAULT_MAX_GENERATIONS,
        maxCells: Int = DEFAULT_MAX_CELLS,
    ): Classification {
        require(maxGenerations >= 0) { "maxGenerations must be non-negative: $maxGenerations" }
        require(maxCells > 0) { "maxCells must be positive: $maxCells" }
        val life = load(cells, rule)
        val seen = HashMap<Long, MutableList<Snapshot>>()
        for (gen in 0..maxGenerations) {
            if (life.population == 0L) return Classification(rule, PatternOutcome.Extinct(gen))
            val shape = shapeOf(life, maxCells)
            if (shape != null) {
                val sameHash = seen.getOrPut(shape.hash) { ArrayList(1) }
                // Equal hashes only suggest a repetition. The earlier generation is computed again
                // from the start and compared cell by cell, so that a collision cannot decide.
                val earlier = sameHash.firstOrNull { snapshot ->
                    val again = load(cells, rule)
                    again.advance(snapshot.generation.toLong())
                    shapeOf(again, maxCells)?.cells.contentEquals(shape.cells)
                }
                if (earlier != null) {
                    val period = gen - earlier.generation
                    val dx = shape.minX - earlier.minX
                    val dy = shape.minY - earlier.minY
                    val population = shape.cells.size
                    val outcome = when {
                        dx != 0L || dy != 0L -> PatternOutcome.Spaceship(earlier.generation, period, dx, dy, population)
                        period == 1 -> PatternOutcome.StillLife(earlier.generation, population)
                        else -> PatternOutcome.Oscillator(earlier.generation, period, population)
                    }
                    return Classification(rule, outcome)
                }
                sameHash.add(Snapshot(gen, shape.minX, shape.minY))
            }
            if (gen < maxGenerations) {
                life.advance(1L)
                if (life.nodeCount > MAX_NODES) life.compact()
            }
        }
        return Classification(rule, PatternOutcome.Unsettled(maxGenerations, life.population, life.boundingBox()))
    }

    /**
     * Parses [rle] and classifies it under [ruleOverride] (or the RLE header's rule, or Conway's).
     */
    @JvmOverloads
    fun classifyRle(
        rle: String,
        ruleOverride: Rule? = null,
        maxGenerations: Int = DEFAULT_MAX_GENERATIONS,
        maxCells: Int = DEFAULT_MAX_CELLS,
    ): Classification {
        val parsed = Rle.read(rle)
        val rule = ruleOverride ?: parsed.rule ?: Rule.CONWAY
        return classify(parsed.cells, rule, maxGenerations, maxCells)
    }

    private fun fitsInLong(box: Bounds): Boolean =
        box.minX.bitLength() <= 62 &&
            box.minY.bitLength() <= 62 &&
            box.maxX.bitLength() <= 62 &&
            box.maxY.bitLength() <= 62
}

private fun formatVelocity(dx: Long, dy: Long, period: Int): String {
    val far = maxOf(abs(dx), abs(dy))
    val near = minOf(abs(dx), abs(dy))
    val divisor = gcd(gcd(far, near), period.toLong())
    val speed = if (period / divisor == 1L) "c" else "c/${period / divisor}"
    val cells = far / divisor
    val times = if (cells == 1L) "" else cells.toString()
    return when (near) {
        0L -> "$times$speed orthogonal"
        far -> "$times$speed diagonal"
        else -> "($cells,${near / divisor})$speed oblique"
    }
}

private fun gcd(a: Long, b: Long): Long {
    var x = abs(a)
    var y = abs(b)
    while (y != 0L) {
        val t = x % y
        x = y
        y = t
    }
    return if (x == 0L) 1L else x
}
