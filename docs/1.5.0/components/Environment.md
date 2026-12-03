# Environment

`io.github.dp3510.core.tools.Environment` — immutable injectable configuration source.

```java
Environment processEnvironment = Environment.system();
Environment isolated = Environment.of(values);
Environment overlaid = isolated.with("CORE_AUTO_START", "false");
```

## API

- `get(key)` returns a value or `null`;
- `with(key, value)` returns an immutable overlaid copy;
- `withAll(map)` returns an immutable copy with multiple overrides;
- `asMap()` returns the immutable backing map.

All environment configuration builders accept an `Environment`. `CoreStarter` and `CoreBootstrap`
also accept one, so tests and upper layers do not need to mutate process environment variables.
