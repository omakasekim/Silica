# Changelog

Versions follow this rule: a bug or security fix increments `0.0.X`, and new functionality
or new platform support increments `0.X.0`.

## [0.4.1] - 2027-01-02

### Fixed

- `HashLife.set` threw `IllegalStateException` after an advance by about 2^60 generations or more, even when the
  pattern was still tiny, as a blinker is after 10^30. Cells from `-2^61` until `2^61` can now always be set, as
  the README says, and anything that lies beyond them stays as it is.

## [0.4.0] - 2026-12-24

### Fixed

- `Rle.write` and `HashLife.toRle` produced files that `Rle.read` refused: gaps of more than 1,000,000
  blank cells, which escaping gliders leave after some millions of generations, and longer live rows.
  Blank runs may now be as long as a pattern is wide, and live runs are split. Sums of run lengths
  can no longer overflow, and the largest size is the same for reading and writing.
- `HashLife[x, y]` returned `false` for live cells past 2^61, which `cells()` listed. It now reads
  any `Long` coordinates.
- A cell outside a `LifeGrid`, `BitLife` or `SandWorld` was read from or written to another row, and in
  `BitLife` could be counted without being part of the grid. This now throws
  `IndexOutOfBoundsException`. `SandWorld.paint` still ignores cells outside, but refuses unknown materials,
  which used to crash a later `step`.
- Grids whose area overflows, such as 65536 x 65536, are refused instead of being created empty.
- Text after the `!` of an RLE file could be taken for a header and make the file fail.
- `PatternClassifier` kept the cells of every generation, which filled the heap on long runs. It now
  keeps a hash each and confirms matches exactly. 100,000 generations of the Gosper gun finish.
- Oblique velocities were not reduced and read `(1,-2)/6c`. They are now `(2,1)c/6 oblique`, and light
  speed is `c` instead of `c/1`.
- Command line: a `--size` too large, running out of memory, and `view` without a display end with a
  message instead of a stack trace. Numbers no longer use the decimal comma of some locales.
  `hashlife --every` keeps its memory bounded.

### Added

- `Rule.parse` reads rules without the slash, such as `b3s23`.

## [0.3.1] - 2026-12-22

- `HashLife.set` now refuses coordinates outside `-2^61 until 2^61` (the new public
  `HashLife.MAX_COORDINATE`) with `IllegalArgumentException`. Before, `Long.MIN_VALUE` and
  `Long.MAX_VALUE` overflowed and silently set the cell at (-4, 0), `-2^62` was written but `get`
  could not read it back, and `2^62` or `Long.MIN_VALUE + 1` grew the root forever and hung. A
  refused edit changes nothing. New test `editsAtTheEdgeOfTheAddressableRangeRoundTripOrFail`.

## [0.3.0] - 2026-11-26

- Exact, translation-invariant `PatternClassifier` backed by `HashLife` on an unbounded plane:
  classifies any finite pattern under any non-`B0` life-like rule as `Extinct`, `StillLife`,
  `Oscillator`, `Spaceship` (with exact period, `(dx, dy)` displacement, and reduced velocity such
  as `c/4 diagonal` or `c/2 orthogonal`), or `Unsettled`.
- New CLI command `silica classify [--pattern NAME | --rle FILE] [--rule RULE] [--max-generations N] [--max-cells N] [--json]`.
- Expanded built-in `Patterns` catalog with `BEACON`, `TOAD`, `LWSS` (lightweight spaceship),
  `PENTADECATHLON` (period-15 oscillator), and HighLife `REPLICATOR`.
- Upgraded Gradle wrapper to `9.9.2`, `actions/setup-java` to `6.3.0`, and enabled automatic
  `main` push & pull-request CI and repository guard triggers.

## [0.2.0] - 2026-11-20

- Every Life engine now runs any life-like `B/S` rule. `BitLife` keeps its Conway shortcut and
  evaluates other rules with a four-bit bit-sliced neighbor count. `HashLife` takes a rule too,
  and rejects `B0` rules, which an unbounded empty plane cannot represent.
- `Rule.notation` gives canonical `B/S` text, `Rule.parse` also accepts the older `S/B` form such
  as `23/3`, and masks outside nine bits are rejected.
- RLE import and export: `Rle.read` returns the header size, rule, name and comments, and
  `Rle.write` produces canonical, line-wrapped RLE. Run lengths, coordinates and the number of
  live cells are bounded, so hostile files fail with a clear error.
- Hashlife queries: `advance(BigInteger)` for any generation count, `boundingBox()`,
  `populationIn(...)` for exact rectangle counts beyond 64 bits, `cells()` and `toRle()`.
- Acorn and diehard join the built-in patterns, with tests against their published lifetimes.
- Command line: `--rle`, `--rule`, `--out`, `--edge` and `--json` options, Hashlife runs by any
  generation count with `--every` sampling, and new `rle` and `bench` commands. Unknown options
  are now rejected.

## 0.1.0

First release.

- Conway's Game of Life and any life-like rule, with double-buffered and bit-parallel engines.
- Hashlife, for advancing patterns across astronomically long spans of time.
- A falling-sand world with sand, water, oil, acid, stone, wood, fire, smoke and steam.
- Chunk sleeping that is proven not to change the outcome of a simulation.
- A command line and a desktop window, with no dependencies beyond the JDK.
