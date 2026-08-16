// What features are allowed to know about each other, and nothing else.
//
// No project dependencies at all — not even on `platform`. That is the invariant this module
// exists to hold: if `contracts` could see the foundation, the foundation could route a feature
// type through it and the whole point would be lost. The two tenant enums live here rather than
// in core/enums for exactly that reason.
