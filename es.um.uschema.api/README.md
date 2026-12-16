# U-Schema Java API Tutorial

How can we add an optional phone number to store customers without modifying the original
schema? We will use [tienda.xmi](examples/schemas/tienda.xmi) to query the model, edit a
copy, and verify on disk what `ClienteVIP` inherited. The API lets you work with `.xmi`
and `.uschema` files without manipulating EMF classes directly.

## Walkthrough

1. [Set up the environment](#set-up-the-environment) and run a first example.
2. [Query and modify Tienda](#query-and-modify-tienda) step by step.
3. [Create a schema](#create-a-schema-and-manage-entities) or [edit attributes per variation](#query-and-edit-attributes).
4. [Explore the eight programs](#run-the-examples-with-maven) and their output files.
5. [Edit keys and relations](#edit-keys-references-and-aggregations), [query from the editor](#query-directly-from-the-editor), and [undo changes](#group-and-undo-changes).

If you previously used `USchemaBuilder`, you will find
the [migration table](#migrating-from-uschemabuilder-to-uschemaeditor) at the end.

## Set up the environment

You need JDK 25 or later and Maven 3.9 or later. Check with `mvn -v` which JDK Maven
uses. From the repository root, install the metamodel once if it is not yet in your
local Maven repository.

```bash
mvn -f es.um.uschema/pom.xml install
```

Enter the module directory and run the tests and the first example. If you are already
in the module directory, omit the `cd` command. **All paths below are relative to this directory.**

```bash
cd es.um.uschema.api
mvn test
mvn compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=es.um.uschema.api.examples.SchemaEditorExample"
```

The program prints the effective attributes of `ClienteVIP`, outputs `Validacion: OK`,
and saves `target/ejemplos/editor/tienda-editada.xmi`. Running it again replaces that output.
If Maven cannot find `es.um.uschema:es.um.uschema`, check that you installed the metamodel
with the same local repository.

## Query and modify Tienda

To try the code in your IDE, import the [Maven project](pom.xml), create a class with a
`public static void main(String[] args)` method, and select the module directory as the
working directory. Add `import java.nio.file.Path;` and `import es.um.uschema.api.*;`
before the class. Paste the four blocks below inside `main`, in order. Each subsequent
section starts an independent example.

### 1. Read the schema

An entity groups its different structures, called **variations**. In `Tienda`, `Pedido`
has two. `Cliente` declares an optional email and does not yet have a phone number. We
use `orElseThrow()` because we know the names in the example file. With external data,
you should also handle the absent case.

```java
var original = USchemaLoader.load(Path.of("examples/schemas/tienda.xmi"));
var clienteOriginal = original.findEntity("Cliente").orElseThrow();
var email = clienteOriginal.findAttribute("email").orElseThrow();
System.out.println("Correo opcional = " + email.optional());
System.out.println("Variaciones de Pedido = "
        + original.findEntity("Pedido").orElseThrow().getVariationCount());
```

### 2. Edit a copy

`USchemaEditor.from` copies the queried model. Select the subtype before editing the
parent and query it again afterward. `findEffectiveAttribute` also searches ancestors,
whereas `findAttribute` only searches local declarations.

```java
var editor = USchemaEditor.from(original);
var vip = editor.findEntity("ClienteVIP").orElseThrow();
editor.findEntity("Cliente").orElseThrow().addAttribute("telefono", "String", true);
assert vip.findAttribute("telefono").isEmpty();
assert vip.findEffectiveAttribute("telefono").orElseThrow().optional();
System.out.println("Original con atributo telefono = " + clienteOriginal.findAttribute("telefono").isPresent());
```

### 3. Validate and save

An empty list indicates that validation found no issues. `save` also validates the model
and rejects saving if it detects errors. Use another directory so the input repository
continues to contain a single schema named `Tienda`.

```java
var problemas = editor.validate();
if (!problemas.isEmpty()) {
    throw new IllegalStateException("Modelo inválido " + problemas);
}
var destino = Path.of("target/tutorial/tienda.xmi");
editor.save(destino);
```

### 4. Check the result

Load the copy from disk to verify the change was saved. To inspect an intermediate state
without writing it to disk, use `editor.snapshot()`.

```java
var copia = USchemaLoader.load(destino);
var telefono = copia.findEntity("ClienteVIP").orElseThrow()
        .findEffectiveAttribute("telefono").orElseThrow();
System.out.println("Atributo telefono heredado y opcional = " + telefono.optional());
```

Expected output from the four blocks:

```text
Correo opcional = true
Variaciones de Pedido = 2
Original con atributo telefono = false
Atributo telefono heredado y opcional = true
```

`mvn test` compiles and runs the Java snippets in this guide with assertions enabled and
temporary copies of the schemas. In your IDE, enable `-ea` to execute the `assert` checks
as well.

## Search entities by feature

Both `SchemaView` and `USchemaEditor` provide these queries. Each entity appears once in
declaration order, even if multiple variations match. The returned list is immutable and
empty if there are no matches. The editor returns live selections, while the view returns
read-only entities.

```java
var editor = USchemaEditor.open("examples/schemas/tienda.xmi");
var vista = editor.snapshot();
assert vista.entitiesWithAttribute("nombre").size() == 2; // Cliente and Producto
assert vista.entitiesWithEffectiveAttribute("nombre").size() == 3; // also ClienteVIP
assert editor.entitiesWithFeature("pk_pedido").size() == 1;
var pedidos = editor.entitiesWithReference(r -> r.targetEntity().equals("Producto"));
var conCorreo = vista.entitiesWithAttribute(a -> a.name().equals("email") && a.optional());

editor.batch(e -> e.entitiesWithAttribute("nombre")
        .forEach(entidad -> entidad.renameAttribute("nombre", "denominacion")));
assert editor.entity("Cliente").findAttribute("denominacion").isPresent();
```

`entitiesWithFeature` searches across local attributes, named keys, references, and
aggregations. To require multiple features at once, use the plural variants:
`entitiesWithFeatures(...)`, `entitiesWithAttributes(...)`,
`entitiesWithEffectiveAttributes(...)`, `entitiesWithReferences(...)`,
`entitiesWithAggregates(...)`, or `entitiesWithKeys(...)` (varargs or
`Collection<String>`). Unlike `searchEntitiesByNameOrFeature`, it excludes the entity name and
requires the full feature name. Per entity, it applies the exact-match rule first, and
otherwise a unique case-insensitive match. Use `entitiesWithKey`, `entitiesWithReference`,
`entitiesWithAggregate`, or `entitiesWithAttribute` to restrict the category. Predicates
receive consolidated local attributes or references. To edit an inherited attribute,
modify the type that declares it.

Use `editor.entity(name)` and `editor.relationshipType(name)` when you expect an existing
type; they throw `IllegalArgumentException` if missing or ambiguous. For optional lookups,
`editor.findEntity(name)` and `editor.findRelationshipType(name)` return an `Optional`.
The same feature- and text-based queries exist for relationship types (`relationshipTypesWith*`,
`searchRelationshipTypes`, and `searchRelationshipTypesByNameOrFeature`):

```java
var red = USchemaEditor.open("examples/schemas/red_social.xmi");
assert red.snapshot().relationshipTypesWithAttribute("desde").size() == 1;
assert red.searchRelationshipTypes("sig").size() == 1;
assert red.relationshipType("sigue").findAttribute("desde").isPresent();
```

## Main classes

| Class / Interface | Purpose |
| --- | --- |
| `USchemaLoader` | Loads a `.xmi` / `.uschema` model from a `Path`, `InputStream`, or existing EMF `USchema`. |
| `USchemaEditor` | Creates schemas from scratch (`create`), edits copies (`from` / `open`), validates, and saves changes. |
| `USchemaWriter` | Serializes a `SchemaView` or `USchema` to disk (`save`, `.xmi` / `.uschema`) or to an `OutputStream` (`write`). |
| `SchemaRepository` | Loads all schemas from a directory with `fromDirectory` and lists their names with `getSchemaNames()`. |
| `SchemaView` | Entry point over a schema: entities, relationship types, searches, and summary (`SchemaSummary`). |
| `EntityView` | Read-only view of an entity: consolidated attributes, keys, variations, inheritance, and outgoing/incoming relations. |
| `RelationshipTypeView` | Read-only view of a relationship type (e.g., property edges in graphs). |
| `VariationView` | Details of a specific `StructuralVariation` (count, timestamps, and features). |
| `RelationView` | Unified view of relations (`REFERENCE`, `AGGREGATE`, `INHERITANCE`) with direction (`OUTGOING` / `INCOMING`) and cardinality. |
| `DataTypeView` | Sealed interface for primitive types, `PList`, `PSet`, `PMap`, `PTuple`, `Null`, and type unions. |

## Create a schema and manage entities

```java
var editor = USchemaEditor.create("Catalogo");
var producto = editor.addEntity("Producto").setRoot(true);
producto.addAttribute("sku", "String");
editor.rename("Tienda").renameEntity("Producto", "Articulo");
producto.addAttribute("precio", "Double"); // The selection still tracks the same entity.
editor.addEntity("Borrador");
editor.removeEntity("Borrador");
editor.save("target/tutorial/creacion/tienda-nueva.xmi");
```

Each new entity starts with one variation of ID 1 and `root` disabled.
`setRoot` always affects the whole entity. Use `editor.getName()`, `producto.getName()`,
and `producto.isRoot()` to query the current state.

Schema and entity names must contain text. The editor rejects duplicate entities even if
only letter casing differs. Renaming an entity preserves its links. To remove an entity,
first remove any links from the rest of the model pointing to the entity or its elements,
such as a reference, aggregation, or inheritance relation. After removal, its selections
are no longer valid.

## Query and edit attributes

Open a file with `USchemaEditor.open` or use `USchemaEditor.from(schema)` to edit a copy
of a `SchemaView`. Entity selections reflect changes immediately.

```java
var editor = USchemaEditor.open("examples/schemas/tienda.xmi");
var cliente = editor.findEntity("Cliente").orElseThrow();
cliente.addAttribute("telefono", "String", true);
cliente.renameAttribute("nombre", "nombreCompleto");
cliente.removeAttribute("email");
System.out.println(cliente.findAttribute("telefono").orElseThrow());
```

By default, all variations of the entity are edited. To restrict an edit to one variation,
use a narrower selection. The original selection still spans all variations.

```java
var pedido = editor.findEntity("Pedido").orElseThrow();
pedido.variation(2).addAttribute("observaciones", "String", true);
pedido.setAttributeType("total", "Decimal"); // all variations of Pedido
pedido.variation(2).setAttributeOptional("total", true);
editor.save("target/tutorial/atributos/tienda-editada.xmi");
var estado = editor.snapshot(); // Independent SchemaView for standard queries
```

- `findEntity`, `findAttribute`, `findEffectiveAttribute`, and editor edits use the same
  lookup rule: exact match first, and if none exists, a single case-insensitive match
  (`Locale.ROOT`). Inherited attributes are edited on the parent.
- `variation(id)` requires a unique match. If the ID is missing or repeated, selection fails.
- `addAttribute` creates the attribute in every selected variation. It is required by default.
  Use the third argument to mark it optional, or a `DataTypeView` for complex types.
- `setAttributeType` accepts a primitive type name or a `DataTypeView` convertible to EMF.
  `setAttributeOptional` changes only optionality. Both preserve key and reference links
  and edit only existing declarations without creating missing attributes. If the attribute
  is missing in any variation, the consolidated view continues to show it as optional even
  if marked required in the others.
- Renaming or removing affects the selected variations where the attribute exists. Each
  operation is rejected before modifying anything if the attribute is not found, multiple
  declarations share the same name in a variation, or the new name is already taken.
- Renaming preserves key and reference links. The editor rejects removing attributes that
  participate in keys or references to protect the model.
- Views and previously returned attributes are snapshots. Re-query the selection or take
  another `snapshot()` to observe changes. Only `save` writes to disk.

Run [SchemaEditorExample.java](src/main/java/es/um/uschema/api/examples/SchemaEditorExample.java)
from the module directory to see a complete quick start (`open`, `batch`, live queries on
subtypes, `validate`, and `save`). The optional first argument changes the output path.

## Run the examples with Maven

From `es.um.uschema.api`, run one line per example. All of them compile the module
and print their output to the console. Paths are resolved from that directory.
The editing commands write to `target/ejemplos/` and replace their own outputs when rerun.
The Java snippets use `target/tutorial/`. Load each model folder separately with
`SchemaRepository.fromDirectory(...)`, which does not recurse into subdirectories. For
instance, the original version of `Musica` goes to `target/ejemplos/musica/` and the
modified one to `target/ejemplos/musica/evolucion/`.
The `Tienda` editing examples require a different output directory from the input directory
so the schema repository does not contain two models named `Tienda`.

```bash
mvn compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=es.um.uschema.api.examples.QueryApiExamples" "-Dexec.args=examples/schemas"
mvn compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=es.um.uschema.api.examples.UniversidadExamples" "-Dexec.args=examples/schemas"
mvn compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=es.um.uschema.api.examples.SchemaEditorExample" "-Dexec.args=target/ejemplos/editor/tienda-editada.xmi"
mvn compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=es.um.uschema.api.examples.ModelEditingExamples" "-Dexec.args=examples/schemas target/ejemplos/modelos"
mvn compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=es.um.uschema.api.examples.PeliculasExamples" "-Dexec.args=target/ejemplos/peliculas/peliculas.xmi"
mvn compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=es.um.uschema.api.examples.MusicaExamples" "-Dexec.args=target/ejemplos/musica"
mvn compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=es.um.uschema.api.examples.AdvancedEditingExample" "-Dexec.args=target/ejemplos/avanzado/tienda-avanzada.xmi"
mvn compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=es.um.uschema.api.examples.FeatureSearchExample" "-Dexec.args=target/ejemplos/busqueda/tienda.xmi"
```

To use the default values, omit the entire `"-Dexec.args=..."` option.

| Example | Optional arguments and result |
| --- | --- |
| [QueryApiExamples](src/main/java/es/um/uschema/api/examples/QueryApiExamples.java) | Schemas directory (default `examples/schemas`). Queries `Tienda` and `RedSocial` without saving changes. |
| [UniversidadExamples](src/main/java/es/um/uschema/api/examples/UniversidadExamples.java) | Schemas directory (default `examples/schemas`). Queries `Universidad` without saving changes. |
| [SchemaEditorExample](src/main/java/es/um/uschema/api/examples/SchemaEditorExample.java) | Output file (default `target/ejemplos/editor/tienda-editada.xmi`). Edits `Cliente` attributes and queries inheritance on `ClienteVIP`. |
| [ModelEditingExamples](src/main/java/es/um/uschema/api/examples/ModelEditingExamples.java) | Schemas directory (default `examples/schemas`) and output directory (default temporary). Creates `Biblioteca` and edits a copy of `Tienda` with `from`. Saves `biblioteca.xmi` and `tienda_modificada.xmi` and queries the reloaded models. If the output directory is omitted, temporary copies are deleted on exit. |
| [PeliculasExamples](src/main/java/es/um/uschema/api/examples/PeliculasExamples.java) | Output XMI file. Demonstrates relationship types and opposite references. Without an argument, deletes the temporary file on exit. |
| [MusicaExamples](src/main/java/es/um/uschema/api/examples/MusicaExamples.java) | Output directory for `musica.uschema` and `evolucion/musica_evolucionada.uschema`. Without an argument, deletes both temporary copies on exit. |
| [AdvancedEditingExample](src/main/java/es/um/uschema/api/examples/AdvancedEditingExample.java) | Output file (default `target/ejemplos/avanzado/tienda-avanzada.xmi`). Modifies keys, references, aggregations, inheritance, and variations of `Tienda`. |
| [FeatureSearchExample](src/main/java/es/um/uschema/api/examples/FeatureSearchExample.java) | Output file (default `target/ejemplos/busqueda/tienda.xmi`). Renames `nombre` to `denominacion` in `Cliente` and `Producto` in a single batch and verifies `ClienteVIP` inheritance after reloading the copy. |

### Schemas included in `examples/schemas/`

- `examples/schemas/tienda.xmi`: hybrid relational/document schema with structural variations, embedded aggregates, references, and inheritance.
- `examples/schemas/red_social.xmi`: graph-oriented schema with a `RelationshipType` (`SIGUE`) and complex types (`PSet`, `PTuple`).
- `examples/schemas/universidad.xmi`: university schema with entity and `RelationshipType` inheritance, composite keys, union types (`Null | String`), collections, aggregations, and references with symmetric opposites.

## Attributes with multiple types

If an attribute has different types across variations, its consolidated view returns
`DataTypeView.UnionDataType` from `type()`. The immutable set `alternatives()` contains
each type once. Its string representation is sorted by name, e.g. `Integer | String`.
When all occurrences share the same type, that type is preserved. Each variation keeps
its original type. Exhaustive `switch` statements over the API must handle
`UnionDataType` or `DataTypeKind.UNION`.

## Cardinalities across variations

For references and aggregations, the consolidated view shows the smallest interval
covering all specified cardinalities. It uses the minimum lower bound and the maximum
upper bound. If any upper bound is unbounded (`-1`), the result is also unbounded (`*`).
For example, `2..*` and `0..3` produce `0..*` in either order.

Unspecified bounds (`0..0`) are ignored. If none are specified, the result is
`Cardinality.unspecified()`. Only variations where the relation appears contribute.
To inspect the original intervals, use each variation's view.

## Optional references

`Cardinality.isOptional()` indicates whether the specified bounds allow zero elements.
It returns `false` for `0..0` because the cardinality is unknown.
For references, `RelationView.optional()` also returns `true` if the reference (same
name and target) is missing in any source variation. For example, a `1..1` reference
present in only one of two variations keeps `1..1` and is considered optional in both
the outgoing and incoming views.

## Inherited attributes and keys

On `EntityView`, `getAttributes()`, `findAttribute()`, and `getKeys()` continue to query
only local declarations. In `tienda.xmi`, `ClienteVIP` declares `nivelFidelidad` and
inherits `id`, `nombre`, and `email` from `Cliente`, as well as the `pk_cliente` key.

```java
var schema = USchemaLoader.load(Path.of("examples/schemas/tienda.xmi"));
var vip = schema.findEntity("ClienteVIP").orElseThrow();
var atributos = vip.getEffectiveAttributes();
var correo = vip.findEffectiveAttribute("email").orElseThrow();
var claves = vip.getEffectiveKeys();
```

Effective queries traverse the entity first and then its ancestors breadth-first, in
parent declaration order. Each type is visited once, even with cycles or diamond
inheritance. The first declaration of each attribute by exact name, and of each key by
name and ordered attribute list, wins. Lookups try the exact name first and then fall
back to case-insensitive matching. Lists are immutable and variation IDs belong to the
type that declared each element.

## Aggregations with multiple targets

Entity and relationship type views consolidate aggregations by name and target type.
For example, if `parte` points to `A` with bounds `1..1` and to `B` with `2..*`, each
target keeps its bounds in both the outgoing and incoming relations.

A declaration with multiple targets contributes its bounds to each target type.
Variations of the same type are grouped into a single entry. Each entry retains the
IDs of the source variations that declare it and is optional if missing in any or
declared optional. An aggregation with no target is preserved separately and generates
no relations. The summary counts consolidated entries. To inspect the original
declaration, use `VariationView.getAggregates()`.

## Opposite references

In each variation, the explicit opposite name takes precedence. If missing, the view
infers it only when all references pointing to that declaration as their opposite agree
on the same non-empty name. Inference does not modify the EMF model.

When consolidating a reference with the same name and target, `ReferenceView.oppositeName()`
returns the single known name across variations. Missing opposites are ignored. If
different names exist, e.g. `owner` and `client`, it returns `Optional.empty()` in any
order, just as when no name is known. To inspect names individually, use
`VariationView.getReferences()`.

## Create, modify, and save models

[ModelEditingExamples.java](src/main/java/es/um/uschema/api/examples/ModelEditingExamples.java)
shows how to create new schemas with `USchemaEditor.create(...)`, edit copies of existing
schemas with `USchemaEditor.from(...)` and `batch(...)` / `rollback()` without mutating
the original, validate with `validate()`, save to XMI with `USchemaEditor.save(...)`,
and query the models after reloading them.

```java
var editor = USchemaEditor.create("Biblioteca");
editor.addEntity("Libro")
        .setRoot(true)
        .addAttribute("isbn", "String")
        .addKey("pk_libro", "isbn");
editor.save(Path.of("target/tutorial/modelos/biblioteca.xmi"));

var tienda = USchemaLoader.load(Path.of("examples/schemas/tienda.xmi"));
var tiendaEditor = USchemaEditor.from(tienda);
tiendaEditor.batch(e -> e.addEntity("Cupon")
        .setRoot(true)
        .addAttribute("codigo", "String"));
tiendaEditor.save(Path.of("target/tutorial/modelos/tienda_modificada.xmi"));
```

## Edit keys, references, and aggregations

```java
var editor = USchemaEditor.create("Comercio");
var cliente = editor.addEntity("Cliente");
var pedido = editor.addEntity("Pedido");
cliente.addAttribute("id", "Long").addKey("pk", "id");
pedido.addAttribute("serie", "String").addAttribute("numero", "Long")
      .addAttribute("clienteId", "Long").addKey("pk", "serie", "numero")
      .addReference("cliente", "Cliente", 1, 1)
      .setReferenceAttributes("cliente", "clienteId");
cliente.addReference("pedidos", "Pedido", 0, -1)
       .setReferenceOpposite("pedidos", "cliente")
       .addAggregate("resumen", "Pedido", 0, 1);
pedido.setKey("pk", "numero", "serie");
cliente.setAggregate("resumen", new Cardinality(1, 2), true, new VariationRef("Pedido", 1));
editor.save("target/tutorial/relaciones/comercio.xmi");
```

- Additions affect the entire selection. Updates and removals apply where the declaration
  exists. Use `variation(id)` to scope the operation. Every call checks names, targets,
  and links before applying changes. Non-empty feature names are required. To modify an
  existing feature, an exact name match is looked up first; if missing, a single
  case-insensitive match is accepted. An ambiguous edit throws `IllegalArgumentException`.
  When adding features, names differing only by case are distinct. An attribute can belong
  to at most one key.
- `setReference(name, target, lower, upper)` preserves attributes and relationship types.
  `setReferenceAttributes` and `setReferenceFeaturedBy` replace links or clear them if
  only given the reference name. Relationship types must exist and contribute all their
  variations. An upper bound of `-1` means unbounded.
- `setReferenceOpposite` requires an unambiguous return reference on the target. The view
  infers the inverse. Use `clearReferenceOpposite` before changing target to unlink both
  directions.
- `addAggregate` and `setAggregate` accept an entity name to include all of its variations;
  in that case optionality is inferred from the bounds. They also accept cardinality,
  explicit optionality, and one or more `VariationRef` instances with unambiguous IDs.
- `removeKey`, `removeReference`, and `removeAggregate` take the local name. Inverse links
  are removed while preserving attributes and target entities.

## Create and edit relationship types

```java
var editor = USchemaEditor.open("examples/schemas/red_social.xmi");
var sigue = editor.findRelationshipType("Sigue").orElseThrow();
sigue.addAttribute("peso", "Double", true)
     .renameAttribute("desde", "fechaInicio");
editor.renameRelationshipType("Sigue", "Follows");

var reacciona = editor.addRelationshipType("Reacciona");
reacciona.addAttribute("tipo", "String").addVariation(2).setCount(10);
editor.removeRelationshipType("Reacciona");
editor.save("target/tutorial/relaciones/red-social-editada.xmi");
```

- `addRelationshipType`, `findRelationshipType`, `relationshipTypes`, `renameRelationshipType`,
  and `removeRelationshipType` follow the same case-insensitive uniqueness rules as entities.
- `RelationshipTypeEditor` shares operations for variations, attributes, keys, references,
  aggregations, and inheritance (`addParent`, `setParents`, `removeParent`).
- Renaming or editing a relationship type preserves `isFeaturedBy` links from associated
  references. To remove it or delete a referenced variation, first unlink any references
  or subtypes pointing to it.

## Query directly from the editor

`USchemaEditor` selections (`EntityEditor`, `RelationshipTypeEditor`, and variation
selections) reflect subsequent edits immediately without needing to call `snapshot()` for
each query:

```java
var editor = USchemaEditor.open("examples/schemas/tienda.xmi");
var vip = editor.findEntity("ClienteVIP").orElseThrow();

// Live queries over keys, references, aggregations, inheritance, and relations
var claves = vip.effectiveKeys();
var correo = vip.findEffectiveAttribute("email").orElseThrow();
var relaciones = vip.outgoingRelations();

// Subsequent edits are immediately visible on the same selection
var cliente = editor.findEntity("Cliente").orElseThrow();
cliente.addAttribute("telefono", "String", true);
assert vip.findEffectiveAttribute("telefono").isPresent();

var sigue = USchemaEditor.open("examples/schemas/red_social.xmi")
        .findRelationshipType("Sigue").orElseThrow();
var refs = sigue.referencingFeatures();
```

- `SchemaTypeEditor` exposes `attributes()`, `keys()`, `references()`, `aggregates()`,
  `parents()`, `subtypes()`, `effectiveAttributes()`, `findEffectiveAttribute(...)`, and
  `effectiveKeys()`.
- On single-variation selections (`variation(id)` or `variationAt(index)`), `variationId()`,
  `count()`, `firstTimestamp()`, and `lastTimestamp()` are also available.
- `EntityEditor` adds `outgoingRelations()`, `incomingRelations()`, `relations()`,
  `relations(RelationKind)`, and `relatedEntities()`.
- `RelationshipTypeEditor` adds `referencingFeatures()`.
- `USchemaEditor` exposes `entities()`, `rootEntities()`, `searchEntities(...)`,
  `searchEntitiesByNameOrFeature(...)`, and `summary()`.

## Reuse a view for repeated queries

Use the editor for a one-off lookup or when you need an editable selection.
For a series of reads between edits, reuse the `SchemaView` returned by
`USchemaLoader.load(...)` or take one `editor.snapshot()` before the loop.
Creating a snapshot copies the model and builds a view. Reusing it avoids
rebuilding a view for each editor search such as `entitiesWithAttribute`.

```java
var editor = USchemaEditor.open("examples/schemas/tienda.xmi");
var cliente = editor.entity("Cliente");
var before = editor.snapshot();
assert before.entitiesWithAttribute("nombre").size() == 2;
assert before.entitiesWithAttribute("telefono").isEmpty();

editor.begin();
try {
    cliente.addAttribute("telefono", "String", true);
    assert cliente.findAttribute("telefono").isPresent();
    assert before.entitiesWithAttribute("telefono").isEmpty();
    var preview = editor.snapshot();
    assert preview.entitiesWithAttribute("telefono").size() == 1;
} finally {
    editor.rollback();
}

var restored = editor.snapshot();
assert restored.entitiesWithAttribute("telefono").isEmpty();
assert editor.entity("Cliente").findAttribute("telefono").isEmpty();
```

A snapshot keeps the state it captured, even after a rollback. Take a new one
when you need the current state. Live editor selections follow edits, but
rollback detaches them, so select the entity again after restoring a checkpoint.

The [performance measurements](benchmarks/README.md) compare snapshot creation
and repeated searches. The trade-off depends on the model and the query mix.

## Lookups, casing, and ambiguity

Both the views (`SchemaView`, `EntityView`, `RelationshipTypeView`, `VariationView`) and
`USchemaEditor` apply the same policy when looking up entities, relationship types,
attributes, and features:

1. **Exact match first:** if an exact match exists, it always wins over any casing variant
   and, in multi-variation selections, scopes the operation strictly to the exact name.
2. **Case-insensitive fallback:** if no exact match exists, a case-insensitive lookup
   (`Locale.ROOT`) is used as long as the result is unique.
3. **Ambiguity:** if multiple candidates coexist differing only in case (e.g., `email`
   and `EMAIL`) and an intermediate name such as `Email` is queried or edited, `find*`
   methods return `Optional.empty()` and edit operations throw `IllegalArgumentException`
   to avoid modifying the wrong attribute.

```java
var editor = USchemaEditor.create("Usuarios");
var usuario = editor.addEntity("Usuario")
        .addAttribute("EMAIL", "String", false)
        .addAttribute("email", "Integer", true)
        .addAttribute("correo", "String", false);

assert usuario.findAttribute("email").orElseThrow().name().equals("email");
assert usuario.findAttribute("EMAIL").orElseThrow().name().equals("EMAIL");
assert usuario.findAttribute("Email").isEmpty(); // ambiguous: email and EMAIL coexist
assert usuario.findAttribute("CORREO").orElseThrow().name().equals("correo"); // unique fallback

// Editing "email" affects only "email"; editing "Email" throws IllegalArgumentException
usuario.setAttributeOptional("email", false);
```

## Group and undo changes

`USchemaEditor` lets you group multiple edits to commit them together or roll them back
to the previous checkpoint without losing changes made before the group:

```java
var editor = USchemaEditor.open("examples/schemas/tienda.xmi");
editor.findEntity("Cliente").orElseThrow().addAttribute("prior", "String", true);

// Preview a change and discard it even if the query fails.
editor.begin();
try {
    var cliente = editor.findEntity("Cliente").orElseThrow();
    cliente.addAttribute("temporal", "String", true);
    System.out.println(cliente.findAttribute("temporal").orElseThrow());
} finally {
    editor.rollback(); // removes "temporal" and keeps "prior"
}

// Or automatically with batch(...): calls commit() on success or rollback() on failure
editor.batch(e -> e.findEntity("Cliente").orElseThrow().addAttribute("vip", "Boolean", true));
```

- `begin()`, `commit()`, and `rollback()` manage a stack of checkpoints, so groups can be
  nested. Calling `commit()` or `rollback()` without an active group throws
  `IllegalStateException`.
- After a `rollback()`, `USchemaEditor` queries (`findEntity`, `snapshot()`, `validate()`,
  `save(...)`) reflect the restored state. Selections obtained before `rollback()` are
  detached; re-query them from `editor`.

## Migrating from `USchemaBuilder` to `USchemaEditor`

`USchemaBuilder` has been retired from the public API and replaced by `USchemaEditor`,
which replaces the lambda-based flow with an imperative model featuring live selections,
pre-save validation, and grouping/undo support (`begin`/`commit`/`rollback` and `batch`).

| `USchemaBuilder` operation | `USchemaEditor` equivalent |
| --- | --- |
| `USchemaBuilder.create(name)` / `.from(view)` | `USchemaEditor.create(name)` / `.from(view)` (or `.open(path)`) |
| `.rename(newName)` | `editor.rename(newName)` |
| `.entity(name, e -> ...)` | `editor.addEntity(name)` (creates variation 1) or `editor.findEntity(name).orElseThrow()` |
| `.removeEntity(name)` | `editor.removeEntity(name)` |
| `.relationshipType(name, rt -> ...)` | `editor.addRelationshipType(name)` or `editor.findRelationshipType(name).orElseThrow()` |
| `.removeRelationshipType(name)` | `editor.removeRelationshipType(name)` |
| `e.root(true/false)` | `entity.setRoot(true/false)` |
| `e.parents(...)` / `addParent(...)` / `removeParent(...)` | `type.setParents(...)` / `addParent(...)` / `removeParent(...)` |
| `e.variation(id, v -> ...)` / `addVariation(id, v -> ...)` | `type.variation(id)` / `type.addVariation(id)` (or `removeVariation(1)` if the initial variation is not wanted) |
| `v.count(n)` / `firstTimestamp(a)` / `lastTimestamp(b)` | `sel.setCount(n)` / `sel.setTimestamps(a, b)` |
| `v.attribute(name, type[, optional])` | `sel.addAttribute(name, type[, optional])` (and `setAttributeType`, `setAttributeOptional`, `renameAttribute`) |
| `v.key(name, attrs...)` / `removeKey(name)` | `sel.addKey(name, attrs...)` (accepts `null` for unnamed key) / `setKey(...)` / `removeKey(name)` |
| `v.reference(name, target, r -> ...)` | `sel.addReference(name, target, lower, upper)` + `setReferenceAttributes(...)`, `setReferenceFeaturedBy(...)`, `setReferenceOpposite(...)` |
| `v.aggregate(name, target, ...)` / `aggregate(name, a -> ...)` | `sel.addAggregate(name, target, lower, upper)` or `addAggregate(name, bounds, optional, VariationRef...)` |
| `.build()` + `USchemaWriter.save(view, path)` | `editor.snapshot()` (to obtain `SchemaView`) and `editor.save(path)` (validates and saves directly) |

Keep two key differences in mind when migrating:

1. **Immediate resolution:** `USchemaEditor` checks on every call that target types
   (`addReference`, `addAggregate`, `setParents`, `setReferenceFeaturedBy`) and opposite
   references (`setReferenceOpposite`) already exist in the schema. Declare entities and
   relationship types first, then link references between them.
2. **Initial variation:** `addEntity(...)` and `addRelationshipType(...)` automatically
   create variation `1`. If you exclusively need variations with another ID (e.g., multiple
   variations with `variationId = 0`), call `.removeVariation(1)` before `.addVariation(0)`.

## Compare schema snapshots

Use `SchemaDiff.compare(before, after)` with two snapshots. Check `hasChanges()`
and print `format()` for a summary. Each modified type reports `newRoot()` when
the entity root flag changes and exposes `previousParents()` and `currentParents()`
in precedence order. Reordering parents can change which inherited attribute wins.

`variationChanges()` compares declarations by zero-based position, including repeated
IDs. Each change records the old and new IDs (absent on addition or removal) and the
feature categories that differ. Counts and timestamps are excluded. Inserting a
variation can also report changes at subsequent positions.
