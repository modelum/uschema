# Opposite references across variations

For each selected reference, `setReferenceOpposite` considers only references on the target
that point back to the source type. An exact name wins. Otherwise all matching declarations
must use the same spelling, ignoring case when comparing them to the query.

EMF stores at most one explicit opposite per reference. If one side has several declarations
across variations, each points to the unique declaration on the other side. The view infers
the inverse name after saving and reloading. Use `clearReferenceOpposite` on the unique
side to remove the entire group.

When both sides have multiple matching declarations, the editor rejects the ambiguous
operation before changing any links. Variation IDs on different types do not define a pairing.
