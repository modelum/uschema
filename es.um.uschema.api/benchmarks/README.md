# Cost of repeated attribute searches

Run from the API module in PowerShell with a JDK (25+) and the metamodel already installed.
The first command builds the module and supplies the classpath through a Surefire report.
Run the last command twice to compare fresh JVMs.

```powershell
mvn -o verify
$report = Get-ChildItem target/surefire-reports/TEST-*.xml | Select-Object -First 1
$cp = ([xml](Get-Content $report.FullName -Raw)).testsuite.properties.property.Where({$_.name -eq "java.class.path"}).value
java -Xmx256m -XX:ActiveProcessorCount=2 -cp $cp benchmarks/ViewCost.java
```

The offline command assumes dependencies are cached. Omit `-o` for the first build if necessary.
This standalone probe checks the ordered names from both searches before timing them.
Each synthetic entity has one variation and an ID. Half also have a price.
There are no links, inheritance, edits or file operations in the timed loops.

## Observations

Windows, Oracle JDK 26+35, 2026-12-16. Each cell gives the two runs in microseconds per
operation. Each run reports the median of seven timed batches after twelve warm-up
batches per operation. Batches contain 300 calls for 20 entities or 30 for 200, multiplied
by 20 for the faster reused query. Results escape via a volatile field.

| Operation | 20 entities | 200 entities |
| --- | ---: | ---: |
| Wrap an existing EMF model as a fresh SchemaView | 43.54 / 42.10 | 307.38 / 592.93 |
| Create editor.snapshot() including the EMF copy | 75.47 / 93.03 | 521.28 / 619.95 |
| editor.entitiesWithAttribute("price") | 31.87 / 42.12 | 311.95 / 325.71 |
| Reuse snapshot.entitiesWithAttribute("price") | 0.55 / 0.51 | 3.87 / 5.46 |

For repeated read-only queries between edits, take one snapshot and reuse it.
Refresh it after changes. Keep editor queries when callers need live selections.
For a single lookup, creating the snapshot cost more than querying the editor here.

The editor reconstructs a view and creates editable results. Wrapping the copied model via
`USchemaLoader.from` measures reconstruction separately on equivalent data. These are
independent timings in fixed order. JIT compilation, garbage collection and system load
can make reconstruction alone appear slower than the full query. Do not subtract these
times or use them as regression thresholds. Profile representative linked models before
considering an editor cache, which would need invalidation on edits and rollback.

## Linked models

Use the same PowerShell setup above and run this command twice in separate JVMs.

```powershell
java -Xmx256m -XX:ActiveProcessorCount=2 -cp $cp benchmarks/ViewCost.java linked
```

Each group of five entities forms an inheritance chain. Its first entity declares
a key on `code`. All entities have two variations, with an optional note on the
second. Both variations reference the next entity through `next`, forming one ring
across groups. Before timing, the probe validates the model and checks that all
four searches return every entity once in declaration order.

Measurements on Windows with Oracle JDK 26+35, 2026-12-16. Cells show medians in
microseconds per operation for two independent runs. The same warm-up and sampling
procedure applies, with 100 calls per batch for 20 entities or 10 for 200, multiplied
by four for reused queries. Model construction and validation are outside timed loops.

| Operation | 20 entities | 200 entities |
| --- | ---: | ---: |
| Rebuild view | 148.62 / 153.86 | 1046.78 / 2035.17 |
| Create snapshot | 209.35 / 749.06 | 5528.58 / 3727.69 |
| Editor effective attribute search | 138.48 / 278.85 | 1505.22 / 1544.84 |
| Reused effective attribute search | 10.26 / 4.86 | 44.01 / 48.14 |
| Editor reference search | 98.43 / 224.70 | 1380.93 / 1371.93 |
| Reused reference search | 5.45 / 6.65 | 40.10 / 59.66 |

On 200 entities, creating a snapshot took longer than a single editor query
in both runs. Repeated searches over a stable model benefited from reusing it.
These full-match queries include result construction. The reference search
matches names without traversing paths. Timings varied across JVMs, especially
for snapshot creation. No edits or rollbacks occurred during measurement.

Before introducing a cache, measure mixed read/write workloads with different
query selectivities and track retained memory. Check that edits and rollbacks
invalidate derived data and that returned editor selections remain live.

## Should the editor cache SchemaView?

**Defer automatic caching.** Use one snapshot for a sequence of read-only
queries on stable data. Use the editor for editable selections and for reads
interleaved with writes.

For 200 linked entities, four effective attribute searches in the first run
cost an estimated 6.02 ms through the editor versus 5.70 ms with one snapshot
and four reads. In the second run the estimates are 6.18 and 3.92 ms.
These totals combine the medians above. They illustrate the value of reuse
without predicting the speed of a cached editor. A snapshot copies the graph
and returns read-only results. An editor cache would still have to construct
live selections. With one search after each edit, every lookup would miss
and the editor would also pay for tracking writes.

### What must stay consistent

- In [USchemaEditor](../src/main/java/es/um/uschema/api/USchemaEditor.java),
  `schemaTypes` builds a view over the current model, then unwraps matches
  into editors. Reusing the view from `snapshot()` would target the copy.
  Summary and selection queries also construct views. A cache limited to
  the top-level search method would leave those costs unchanged.
- [SchemaView](../src/main/java/es/um/uschema/api/SchemaView.java) indexes
  names, inheritance and relationships. A parent edit can change results
  for descendants. A reference edit can affect the target's incoming links.
  A write through a previously obtained selection must be visible to the
  next query, even inside a batch before commit.
- Both rollback and a failed batch call `restore`. The root survives while
  its children are replaced with objects from a checkpoint. Even a rollback
  with no intervening edits can detach the old selections. Matching root
  identity or restoring an earlier cached view would return stale objects.

### If live searches become a bottleneck

Prototype one lazy view per editor. Drop it on any write and before restore,
then rebuild on the next query. Keep attachment checks and create fresh
selections on every search. Explicit invalidation requires passing shared
state to nested editors and covering partial writes that throw. An EMF
content adapter could observe nested writes instead, at the cost of attaching
listeners across the graph and handling subtree additions and removals.

Compare both approaches with fresh views for 1, 4 and 20 reads per edit,
including selective and full matches. Measure elapsed time and retained heap
after repeated edits and rollbacks. Check ordered results and summaries
against fresh views after renames, inherited changes, link removal, nested
rollback and failed batches. Verify that new selections edit the current
graph and detached ones still fail. Adopt a cache only if representative
live workflows improve with acceptable memory and write costs.
