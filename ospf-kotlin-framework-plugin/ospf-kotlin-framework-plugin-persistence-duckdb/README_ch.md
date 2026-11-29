# ospf-kotlin-framework-plugin-persistence-duckdb

:us: [English](README.md) | :cn: 简体中文

DuckDB 持久化插件，为 Ktorm、MyBatis-Plus 和 Spring JdbcClient 共享 DBCP 数据源。

## 公开 API

| 符号 | 类型 | 说明 |
| --- | --- | --- |
| `DuckDBClientKey` | data class | 客户端查找键（名称） |
| `DuckDBConfigBuilder` / `DuckDBConfig` | 配置 | 数据库路径或 JDBC URL、客户端名称、连接属性和连接池设置 |
| `DuckDB.initKtorm` | 工厂 | 返回包含 DuckDB 查询方言的 `Ret<KtormBackend>` |
| `DuckDB.initMybatis` | 工厂 | 返回使用 DuckDB 方言的 `Ret<MybatisBackend>` |
| `DuckDB.initJdbcClient` | 工厂 | 返回包含 DuckDB SQL 方言的 `Ret<JdbcClientBackend>` |
| `DuckDB.get*` | 查找 | 按配置、键或名称获取后端 |
| `DuckDB.close` | 生命周期 | 关闭并移除共享数据源，返回 `Try` |

## 快速开始

`url` 可接受数据库文件路径、`:memory:` 或完整的 `jdbc:duckdb:` URL。三个适配器工厂都返回 `Ret`；使用后端前应处理 `Ok`、`Failed` 和 `Fatal`。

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

`DuckDB.initJdbcClient { ... }` 返回 `JdbcClientBackend`，`DuckDB.initMybatis { ... }` 返回 MyBatis-Plus 后端。同一客户端名称下的三种适配器共用一个 DBCP 数据源。

## URL 处理

- 文件路径 `data/analytics.duckdb` 会转换为 `jdbc:duckdb:data/analytics.duckdb`。
- `:memory:`、`memory:`、`jdbc:duckdb:` 和 `jdbc:duckdb::memory:` 会按客户端名称创建具名内存数据库，使连接池内的连接访问同一个数据库。
- 已带名称的内存数据库 URL 或文件数据库 URL（包括 `;key=value` 选项）会原样传递。
- 文件数据库的父目录必须在初始化前存在。

## 连接池

插件为每个客户端名称管理一个 Apache Commons DBCP2 数据源。可通过 `DuckDBConfigBuilder` 配置 `maxTotal`、`maxIdle`、`maxOpenPreparedStatements` 和 DuckDB JDBC 属性。不再使用插件管理的连接池时，调用 `DuckDB.close(DuckDBClientKey("analytics"))`；重复关闭会成功。关闭后，该键下已有的 Ktorm、JdbcClient 和 MyBatis 后端也会失效。

## 测试

集成测试使用隔离的临时 DuckDB 文件，无需外部数据库服务。
