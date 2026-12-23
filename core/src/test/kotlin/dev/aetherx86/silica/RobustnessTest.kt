package dev.omakasekim.silica

import java.math.BigInteger
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RobustnessTest {
    private fun hashOf(rle: String, rule: Rule = Rule.CONWAY): HashLife {
        val life = HashLife(rule)
        for ((x, y) in Rle.parse(rle)) life[x.toLong(), y.toLong()] = true
        return life
    }

    @Test
    fun coordinatesOutsideAGridAreRefusedInsteadOfWrappingToAnotherRow() {
        val reference = LifeGrid(10, 10)
        val packed = BitLife(10, 10)
        for ((x, y) in listOf(10 to 0, -1 to 5, 0 to 10, 0 to -1, 63 to 3)) {
            assertFailsWith<IndexOutOfBoundsException> { reference[x, y] = true }
            assertFailsWith<IndexOutOfBoundsException> { packed[x, y] = true }
            assertFailsWith<IndexOutOfBoundsException> { reference[x, y] }
            assertFailsWith<IndexOutOfBoundsException> { packed[x, y] }
        }
        assertEquals(0, reference.population())
        assertEquals(0L, packed.population())
        val sand = SandWorld(10, 10)
        assertFailsWith<IndexOutOfBoundsException> { sand[10, 0] }
        assertFailsWith<IllegalArgumentException> { sand.paint(1, 1, Material.COUNT) }
        assertFailsWith<IllegalArgumentException> { sand.paint(1, 1, -1) }
        sand.step()
    }

    @Test
    fun gridsTooLargeForAnArrayAreRefused() {
        // 65536 x 65536 overflowed to an empty grid, and others to a small or negative size.
        assertFailsWith<IllegalArgumentException> { LifeGrid(65_536, 65_536) }
        assertFailsWith<IllegalArgumentException> { SandWorld(65_536, 65_536) }
        assertFailsWith<IllegalArgumentException> { BitLife(Int.MAX_VALUE, Int.MAX_VALUE) }
        assertFailsWith<IllegalArgumentException> { BitLife(1 shl 22, 1 shl 16) }
    }

    @Test
    fun cellsBeyondTheEditableRangeAreStillReadCorrectly() {
        val glider = hashOf(Patterns.GLIDER)
        // 2^64 generations move a glider 2^62 cells, past what can be edited but not past a Long.
        glider.advancePowerOfTwo(64)
        val cells = glider.cells()
        assertEquals(5, cells.size)
        for ((x, y) in cells) assertTrue(glider[x, y], "($x, $y)")
        assertFalse(glider[Long.MAX_VALUE, Long.MAX_VALUE])
        assertFalse(glider[Long.MIN_VALUE, Long.MIN_VALUE])
    }

    @Test
    fun whatTheWriterProducesCanBeReadBack() {
        // Escaping gliders leave gaps of millions of blank cells and rows.
        val gun = hashOf(Patterns.R_PENTOMINO)
        gun.advancePowerOfTwo(23)
        val rle = gun.toRle()
        val box = gun.boundingBox()!!
        assertTrue(box.width > BigInteger.valueOf(1_000_000))
        val expected = gun.cells().map { (x, y) -> (x - box.minX.toLong()).toInt() to (y - box.minY.toLong()).toInt() }
        assertEquals(expected, Rle.read(rle).cells)

        val row = (0 until 1_200_000).map { it to 0 }
        assertEquals(row, Rle.read(Rle.write(row)).cells)
        val far = listOf(0 to 0, Rle.MAX_COORDINATE - 1 to 0, 5 to Rle.MAX_COORDINATE - 1)
        assertEquals(far, Rle.read(Rle.write(far)).cells)
        assertFailsWith<IllegalArgumentException> { Rle.write(listOf(0 to 0, Rle.MAX_COORDINATE to 0)) }
        assertFailsWith<IllegalArgumentException> { Rle.write(listOf(Int.MIN_VALUE to 0, Int.MAX_VALUE to 0)) }
    }

    @Test
    fun sumsOfRunLengthsCannotOverflow() {
        assertFailsWith<IllegalArgumentException> { Rle.parse("1073741824b1073741824bo!") }
        assertFailsWith<IllegalArgumentException> { Rle.parse("1073741824$1073741824\$o!") }
        assertFailsWith<IllegalArgumentException> { Rle.parse("99999999999999999999999b!") }
    }

    @Test
    fun textAfterThePatternIsIgnored() {
        val read = Rle.read("3o!\nx marks the spot\n#C not a comment of the pattern\nzzz\n")
        assertEquals(listOf(0 to 0, 1 to 0, 2 to 0), read.cells)
        assertEquals(null, read.rule)
        assertEquals(emptyList(), read.comments)
    }

    @Test
    fun rulesWithoutASlashAreRead() {
        assertEquals(Rule.CONWAY, Rule.parse("b3s23"))
        assertEquals(Rule.parse("B36/S23"), Rule.parse("B36S23"))
        assertFailsWith<IllegalArgumentException> { Rule.parse("323") }
    }

    @Test
    fun obliqueVelocitiesAreReducedAndNamedLikeTheOthers() {
        fun velocity(dx: Long, dy: Long, period: Int) = PatternOutcome.Spaceship(0, period, dx, dy, 1).velocity
        assertEquals("(2,1)c/6 oblique", velocity(1, -2, 6))
        assertEquals("(2,1)c/5 oblique", velocity(4, 2, 10))
        assertEquals("c orthogonal", velocity(3, 0, 3))
        assertEquals("c/4 diagonal", velocity(1, 1, 4))
        assertEquals("2c/5 orthogonal", velocity(0, -2, 5))
    }

    @Test
    fun aLongClassificationDoesNotKeepEveryGeneration() {
        // Kept whole, these generations alone would need more than the 1 GiB of the test heap.
        val result = PatternClassifier.classifyRle(Patterns.GOSPER_GUN, maxGenerations = 45_000)
        assertTrue(result.outcome is PatternOutcome.Unsettled)
        // Settling late is still found exactly, gliders and all having to be accounted for.
        assertEquals(PatternOutcome.Extinct(130), PatternClassifier.classifyRle(Patterns.DIEHARD).outcome)
    }

    /** Sleeping must not change anything, whatever the size of a chunk and however painting is timed. */
    @Test
    fun sleepingNeverChangesARandomWorld() {
        val random = Random(20261224)
        repeat(60) { round ->
            val width = 1 + random.nextInt(40)
            val height = 1 + random.nextInt(40)
            val chunk = 1 + random.nextInt(9)
            val seed = random.nextLong()
            val asleep = SandWorld(width, height, seed, chunk, sleeping = true)
            val awake = SandWorld(width, height, seed, chunk, sleeping = false)
            repeat(120) { frame ->
                repeat(if (frame % 40 == 0) width * height / 3 else random.nextInt(3)) {
                    val x = random.nextInt(width)
                    val y = random.nextInt(height)
                    val type = random.nextInt(Material.COUNT)
                    asleep.paint(x, y, type)
                    awake.paint(x, y, type)
                }
                asleep.step()
                awake.step()
                assertContentEquals(awake.snapshot(), asleep.snapshot(), "round $round frame $frame, $width x $height by $chunk")
            }
        }
    }
}
