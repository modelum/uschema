# Variation selections in USchemaEditor

Use `variation(id)` for a unique ID or `variationAt(index)` for a zero-based position.
On either selection, `attributes()`, `keys()`, `references()` and `aggregates()` describe only
the selected variation. The same applies to relationship types.

`effectiveAttributes()`, `findEffectiveAttribute(name)` and `effectiveKeys()` add inherited
features from the parents, consolidated across their variations. Only declarations in the
selected variation can shadow inherited features. Sibling variations are excluded.

Graph queries describe the whole type. This includes parents, subtypes, incoming and
outgoing relations, related entities and referencing features of a relationship type.
A reference can point to an entity without selecting a target variation. To inspect just
the outgoing declarations of one variation, use its `references()` and `aggregates()`.

For example, `editor.entity("Pedido").variation(2).aggregates()` is empty in Tienda.
The entity graph still includes the shipping address declared by variation 1.
