# The U-Schema metamodel

U-Schema is a unified logical model that integrates the concepts and rules of both the relational model and the four most common NoSQL data models: columnar, document, graph, and key–value.

<figure>
    <img src="es.um.uschema/model/uschema.png" align="center"/>
</figure>
<br/>

## Try the Java API

The [Java API tutorial](es.um.uschema.api/README.md) walks through
loading a store schema, querying its entities, editing a copy, validating it and
reopening the saved model. You can also create a schema from scratch.

Use JDK 25 or later and Maven 3.9+. From the repository root, install the metamodel
once if it is missing from your local Maven repository.

```bash
mvn -f es.um.uschema/pom.xml install
```

Run the tests and the first editing example from the API module so its relative
paths resolve correctly.

```bash
cd es.um.uschema.api
mvn test
mvn compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=es.um.uschema.api.examples.SchemaEditorExample"
```

Look for `Validacion: OK` and the path to `target/ejemplos/editor/tienda-editada.xmi`.
The example adds an optional phone number to `Cliente`, shows the inherited
attributes of `ClienteVIP` and leaves [the input file](es.um.uschema.api/examples/schemas/tienda.xmi)
unchanged. Running it again replaces the output.

## Projects

* `es.um.uschema`: The metamodel definition in an ecore file, and the generated java classes for this metamodel.
* [`es.um.uschema.api`](es.um.uschema.api/README.md): Java API for creating, querying, editing and saving schemas.
* `es.um.uschema.utils`: Utilities to handle U-Schema models easily, load and store models.
* `es.um.uschema.design`: A Sirius Viewpoint project to provide a visual representation of U-Schema models.

## Related publications

* Carlos Javier Fernández Candel, Diego Sevilla Ruiz, Jesús García Molina, [A unified metamodel for NoSQL and relational databases](https://www.sciencedirect.com/science/article/pii/S0306437921001149). Information Systems 104: 101898.
