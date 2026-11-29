# ospf-kotlin-framework-plugin-persistence-duckdb

:us: English | :cn: [简体中文](README_ch.md)

DuckDB persistence plugin with a shared DBCP datasource for Ktorm, MyBatis-Plus, and Spring JdbcClient.

## Public API

| Symbol | Kind | Description |
| --- | --- | --- |
| `DuckDBClientKey` | data class | Client lookup key (name) |
| `DuckDBConfigBuilder` / `DuckDBConfig` | configuration | Database path or JDBC URL, client name, connection properties, and pool settings |
| `DuckDB.initKtorm` | factory | Returns `Ret<KtormBackend>` with the DuckDB query dialect |
| `DuckDB.initMybatis` | factory | Returns `Ret<MybatisBackend>` configured for DuckDB |
| `DuckDB.initJdbcClient` | factory | Returns `Ret<JdbcClientBackend>` with the DuckDB SQL dialect |
| `DuckDB.get*` | lookup | Gets a backend by config, key, or name |
| `DuckDB.close` | lifecycle | Closes and removes the shared datasource; returns `Try` |

## Quick Start

`url` accepts a database file path, `:memory:`, or a complete `jdbc:duckdb:` URL. All three adapter factories return `Ret`; handle `Ok`, `Failed`, and `Fatal` before using the backend.

```kotlin
val backend = DuckDB.initKtorm {
    url = "data/analytics.duckdb"
    name = "analytics"
    maxTotal = 4
}

if (backend.ok) {
    val database = backend.value!!.database
    val dialect = backend.value!!.dialect
}
```

`DuckDB.initJdbcClient { ... }` returns a `JdbcClientBackend`, and `DuckDB.initMybatis { ... }` returns a MyBatis-Plus backend. The three adapters share one DBCP datasource for the same client name.

## URL Handling

- A file path such as `data/analytics.duckdb` becomes `jdbc:duckdb:data/analytics.duckdb`.
- `:memory:`, `memory:`, `jdbc:duckdb:`, and `jdbc:duckdb::memory:` create a named in-memory database derived from the client name, so pooled connections see the same database.
- A URL with a named memory database or a file database, including `;key=value` options, is passed through unchanged.
- The parent directory of a file database must exist before initialization.

## Connection Pool

The plugin owns one Apache Commons DBCP2 datasource per client name. Configure `maxTotal`, `maxIdle`, `maxOpenPreparedStatements`, and DuckDB JDBC properties through `DuckDBConfigBuilder`. Call `DuckDB.close(DuckDBClientKey("analytics"))` when the managed pool is no longer needed; repeated closes succeed. Closing it also affects existing Ktorm, JdbcClient, and MyBatis backends for that key.

## Tests

The integration tests use isolated temporary DuckDB files and require no external database service.
