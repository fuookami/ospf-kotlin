/**
 * DuckDB 数据库客户端管理 / DuckDB database client management
 *
 * 提供 DuckDB 数据源的初始化和管理功能。 / Provides DuckDB datasource initialization and management.
*/
package fuookami.ospf.kotlin.framework.persistence

import kotlinx.serialization.Serializable
import org.apache.commons.dbcp2.BasicDataSource
import org.ktorm.database.Database
import org.springframework.jdbc.core.simple.JdbcClient
import fuookami.ospf.kotlin.utils.error.*
import fuookami.ospf.kotlin.utils.functional.*
import fuookami.ospf.kotlin.framework.persistence.query.RelationalQueryDialect
import fuookami.ospf.kotlin.framework.persistence.mybatis.MybatisBackend
import fuookami.ospf.kotlin.framework.persistence.mybatis.MybatisBackendFactory
import fuookami.ospf.kotlin.framework.persistence.mybatis.MybatisDialect
import fuookami.ospf.kotlin.framework.persistence.jdbcclient.JdbcClientBackend

/**
 * DuckDB 客户端键
 * DuckDB client key
 *
 * @property name 客户端名称 / Client name
*/
data class DuckDBClientKey(
    val name: String
)

/**
 * DuckDB 配置构建器 / DuckDB configuration builder
 *
 * @property url 数据库文件路径、内存标识或 JDBC URL / Database file path, memory marker, or JDBC URL
 * @property name 客户端名称 / Client name
 * @property properties 额外连接属性 / Additional connection properties
 * @property maxTotal 最大连接数 / Maximum total connections
 * @property maxIdle 最大空闲连接数 / Maximum idle connections
 * @property maxOpenPreparedStatements 最大预编译语句数 / Maximum open prepared statements
*/
data class DuckDBConfigBuilder(
    var url: String? = null,
    var name: String? = null,
    val properties: MutableMap<String, String> = mutableMapOf(),
    var maxTotal: Int = 20,
    var maxIdle: Int = 10,
    var maxOpenPreparedStatements: Int = 100
) {
    /**
     * 构建 DuckDB 配置
     * Build DuckDB configuration
     *
     * @return 配置实例，参数不完整时返回 null / Configuration instance, or null if parameters are incomplete
    */
    operator fun invoke(): DuckDBConfig? {
        return buildRet().value
    }

    /**
     * 构建并校验 DuckDB 配置 / Build and validate DuckDB configuration.
     *
     * @return 配置结果 / Configuration result
    */
    fun buildRet(): Ret<DuckDBConfig> {
        val url = url?.takeIf { it.isNotBlank() }
            ?: return Failed(ErrorCode.IllegalArgument, "DuckDB 路径或 URL 未设置 / DuckDB path or URL is not set")
        val name = name?.takeIf { it.isNotBlank() }
            ?: return Failed(ErrorCode.IllegalArgument, "DuckDB 客户端名称未设置 / DuckDB client name is not set")
        if (maxTotal <= 0 || maxIdle < 0 || maxIdle > maxTotal || maxOpenPreparedStatements < 0) {
            return Failed(ErrorCode.IllegalArgument, "DuckDB 连接池配置无效 / DuckDB connection pool settings are invalid")
        }
        return ok(
            DuckDBConfig(
                url = url,
                name = name,
                properties = properties.toMap(),
                maxTotal = maxTotal,
                maxIdle = maxIdle,
                maxOpenPreparedStatements = maxOpenPreparedStatements
            )
        )
    }
}

/**
 * DuckDB 配置数据
 * DuckDB configuration data
 *
 * @property url 数据库文件路径、内存标识或 JDBC URL / Database file path, memory marker, or JDBC URL
 * @property name 客户端名称 / Client name
 * @property properties 额外连接属性 / Additional connection properties
 * @property maxTotal 最大连接数 / Maximum total connections
 * @property maxIdle 最大空闲连接数 / Maximum idle connections
 * @property maxOpenPreparedStatements 最大预编译语句数 / Maximum open prepared statements
*/
@Serializable
data class DuckDBConfig(
    val url: String,
    val name: String,
    val properties: Map<String, String> = emptyMap(),
    val maxTotal: Int = 20,
    val maxIdle: Int = 10,
    val maxOpenPreparedStatements: Int = 100
) {
    /** 客户端键 / Client key */
    val key get() = DuckDBClientKey(name = name)
}

/**
 * DuckDB 客户端管理器 / DuckDB client manager
 *
 * 管理多个 DuckDB 数据源实例，按名称索引。 / Manages multiple DuckDB datasource instances, indexed by name.
*/
object DuckDB {
    @get:Synchronized
    private val clients: MutableMap<DuckDBClientKey, BasicDataSource> = LinkedHashMap()

    private fun memoryLabel(name: String): String {
        return name.map { character ->
            if (character.isLetterOrDigit() || character == '_' || character == '-' || character == '.') {
                character
            } else {
                '_'
            }
        }.joinToString("")
    }

    private fun namedMemoryUrl(name: String): String {
        return "jdbc:duckdb::memory:${memoryLabel(name)}"
    }

    private fun jdbcUrl(location: String, name: String): String {
        val trimmed = location.trim()
        if (trimmed == ":memory:" || trimmed == "memory:" || trimmed.equals("jdbc:duckdb", ignoreCase = true)) {
            return namedMemoryUrl(name)
        }
        if (!trimmed.startsWith("jdbc:duckdb:", ignoreCase = true)) {
            return "jdbc:duckdb:${trimmed.replace('\\', '/')}"
        }
        val suffix = trimmed.substring("jdbc:duckdb:".length)
        val database = suffix.substringBefore(';').trim()
        if (database.isEmpty() || database == ":memory:" || database == "memory:") {
            val options = suffix.substringAfter(';', "")
            return if (options.isEmpty()) {
                namedMemoryUrl(name)
            } else {
                "${namedMemoryUrl(name)};$options"
            }
        }
        return trimmed
    }

    private fun dataSource(config: DuckDBConfig): Ret<BasicDataSource> {
        if (config.url.isBlank() || config.name.isBlank() || config.maxTotal <= 0 ||
            config.maxIdle < 0 || config.maxIdle > config.maxTotal || config.maxOpenPreparedStatements < 0
        ) {
            return Failed(ErrorCode.IllegalArgument, "DuckDB 配置无效 / DuckDB configuration is invalid")
        }
        clients[config.key]?.let { return ok(it) }
        return try {
            val dataSource = BasicDataSource().apply {
                driverClassName = "org.duckdb.DuckDBDriver"
                url = jdbcUrl(config.url, config.name)
                maxTotal = config.maxTotal
                maxIdle = config.maxIdle
                maxOpenPreparedStatements = config.maxOpenPreparedStatements
                for ((key, value) in config.properties) {
                    addConnectionProperty(key, value)
                }
            }
            clients[config.key] = dataSource
            ok(dataSource)
        } catch (e: Exception) {
            Failed(
                ErrorCode.ApplicationError,
                "无法创建 DuckDB 数据源，请检查路径、配置和驱动 / Unable to create DuckDB datasource; check path, configuration, and driver"
            )
        }
    }

    private fun jdbcClient(dataSource: BasicDataSource): Ret<JdbcClientBackend> {
        return try {
            ok(JdbcClientBackend(JdbcClient.create(dataSource), DuckDBJdbcClientDialect))
        } catch (e: Exception) {
            Failed(ErrorCode.ApplicationError, "无法创建 DuckDB JdbcClient / Unable to create DuckDB JdbcClient")
        }
    }

    private fun ktormBackend(dataSource: BasicDataSource): Ret<KtormBackend> {
        return try {
            ok(
                KtormBackend(
                    database = Database.connect(dataSource, DuckDBKtormDialect),
                    dialect = RelationalQueryDialect.DuckDB
                )
            )
        } catch (e: Exception) {
            Failed(ErrorCode.ApplicationError, "无法创建 DuckDB Ktorm 后端 / Unable to create DuckDB Ktorm backend")
        }
    }

    private fun mybatisBackend(dataSource: BasicDataSource): Ret<MybatisBackend> {
        return MybatisBackendFactory.create(dataSource, MybatisDialect.DuckDB)
    }

    /**
     * 初始化并获取 DuckDB 数据库连接 / Initialize and get a DuckDB database connection
     *
     * @param builder 配置构建器 lambda / Configuration builder lambda
     * @return Ktorm 数据库实例，初始化失败时返回 null / Ktorm database instance, or null if initialization fails
    */
    @Synchronized
    fun init(builder: DuckDBConfigBuilder.() -> Unit): Database? {
        val config = DuckDBConfigBuilder()
        builder(config)
        return config()?.let { this(it) }
    }

    /**
     * 初始化并获取 JdbcClient / Initialize and get a JdbcClient.
     *
     * @param builder 配置构建器 lambda / Configuration builder lambda
     * @return JdbcClient 后端或结构化错误 / JdbcClient backend or structured error
    */
    @Synchronized
    fun initJdbcClient(builder: DuckDBConfigBuilder.() -> Unit): Ret<JdbcClientBackend> {
        val configBuilder = DuckDBConfigBuilder()
        builder(configBuilder)
        return when (val config = configBuilder.buildRet()) {
            is Ok -> getJdbcClient(config.value)
            is Failed -> Failed(config.error)
            is Fatal -> Fatal(config.errors)
        }
    }

    /**
     * 初始化并获取 Ktorm 后端 / Initialize and get a Ktorm backend.
     *
     * @param builder DuckDB 配置构建器 / DuckDB configuration builder
     * @return Ktorm 后端或结构化错误 / Ktorm backend or structured failure
    */
    @Synchronized
    fun initKtorm(builder: DuckDBConfigBuilder.() -> Unit): Ret<KtormBackend> {
        val configBuilder = DuckDBConfigBuilder()
        builder(configBuilder)
        return when (val config = configBuilder.buildRet()) {
            is Ok -> getKtormBackend(config.value)
            is Failed -> Failed(config.error)
            is Fatal -> Fatal(config.errors)
        }
    }

    /**
     * 初始化并获取 MyBatis 后端 / Initialize and get a MyBatis backend.
     *
     * @param builder DuckDB 配置构建器 / DuckDB configuration builder
     * @return MyBatis 后端或结构化错误 / MyBatis backend or structured failure
    */
    @Synchronized
    fun initMybatis(builder: DuckDBConfigBuilder.() -> Unit): Ret<MybatisBackend> {
        val configBuilder = DuckDBConfigBuilder()
        builder(configBuilder)
        return when (val config = configBuilder.buildRet()) {
            is Ok -> getMybatisBackend(config.value)
            is Failed -> Failed(config.error)
            is Fatal -> Fatal(config.errors)
        }
    }

    /**
     * 按配置获取 Ktorm 后端 / Get a Ktorm backend by configuration.
     *
     * @param config DuckDB 配置 / DuckDB configuration
     * @return Ktorm 后端或结构化错误 / Ktorm backend or structured failure
    */
    @Synchronized
    fun getKtormBackend(config: DuckDBConfig): Ret<KtormBackend> {
        return when (val source = dataSource(config)) {
            is Ok -> ktormBackend(source.value)
            is Failed -> Failed(source.error)
            is Fatal -> Fatal(source.errors)
        }
    }

    /**
     * 按键获取 Ktorm 后端 / Get a Ktorm backend by key.
     *
     * @param key DuckDB 客户端键 / DuckDB client key
     * @return Ktorm 后端或结构化错误 / Ktorm backend or structured failure
    */
    @Synchronized
    fun getKtormBackend(key: DuckDBClientKey): Ret<KtormBackend> {
        val dataSource = clients[key]
            ?: return Failed(
                ErrorCode.DataNotFound,
                "未找到 DuckDB 客户端 '${key.name}' / DuckDB client '${key.name}' was not found"
            )
        return ktormBackend(dataSource)
    }

    /**
     * 按名称获取 Ktorm 后端 / Get a Ktorm backend by client name.
     *
     * @param name DuckDB 客户端名称 / DuckDB client name
     * @return Ktorm 后端或结构化错误 / Ktorm backend or structured failure
    */
    @Synchronized
    fun getKtormBackend(name: String): Ret<KtormBackend> {
        return getKtormBackend(DuckDBClientKey(name))
    }

    /**
     * 获取或创建 JdbcClient 后端 / Get or create a JdbcClient backend.
     *
     * @param config DuckDB 配置 / DuckDB configuration
     * @return JdbcClient 后端或结构化错误 / JdbcClient backend or structured error
    */
    @Synchronized
    fun getJdbcClient(config: DuckDBConfig): Ret<JdbcClientBackend> {
        return when (val source = dataSource(config)) {
            is Ok -> jdbcClient(source.value)
            is Failed -> Failed(source.error)
            is Fatal -> Fatal(source.errors)
        }
    }

    /**
     * 按键获取 JdbcClient 后端 / Get a JdbcClient backend by key.
     *
     * @param key 客户端键 / Client key
     * @return JdbcClient 后端或未找到错误 / JdbcClient backend or not-found error
    */
    @Synchronized
    fun getJdbcClient(key: DuckDBClientKey): Ret<JdbcClientBackend> {
        val dataSource = clients[key]
            ?: return Failed(
                ErrorCode.DataNotFound,
                "未找到 DuckDB 客户端 '${key.name}' / DuckDB client '${key.name}' was not found"
            )
        return jdbcClient(dataSource)
    }

    /**
     * 按名称获取 JdbcClient 后端 / Get a JdbcClient backend by client name.
     *
     * @param name 客户端名称 / Client name
     * @return JdbcClient 后端或未找到错误 / JdbcClient backend or not-found error
    */
    @Synchronized
    fun getJdbcClient(name: String): Ret<JdbcClientBackend> {
        return getJdbcClient(DuckDBClientKey(name))
    }

    /**
     * 按配置获取 MyBatis 后端 / Get a MyBatis backend by configuration.
     *
     * @param config DuckDB 配置 / DuckDB configuration
     * @return MyBatis 后端或结构化错误 / MyBatis backend or structured failure
    */
    @Synchronized
    fun getMybatisBackend(config: DuckDBConfig): Ret<MybatisBackend> {
        return when (val source = dataSource(config)) {
            is Ok -> mybatisBackend(source.value)
            is Failed -> Failed(source.error)
            is Fatal -> Fatal(source.errors)
        }
    }

    /**
     * 按键获取 MyBatis 后端 / Get a MyBatis backend by key.
     *
     * @param key DuckDB 客户端键 / DuckDB client key
     * @return MyBatis 后端或结构化错误 / MyBatis backend or structured failure
    */
    @Synchronized
    fun getMybatisBackend(key: DuckDBClientKey): Ret<MybatisBackend> {
        val dataSource = clients[key]
            ?: return Failed(
                ErrorCode.DataNotFound,
                "未找到 DuckDB 客户端 '${key.name}' / DuckDB client '${key.name}' was not found"
            )
        return mybatisBackend(dataSource)
    }

    /**
     * 按名称获取 MyBatis 后端 / Get a MyBatis backend by client name.
     *
     * @param name DuckDB 客户端名称 / DuckDB client name
     * @return MyBatis 后端或结构化错误 / MyBatis backend or structured failure
    */
    @Synchronized
    fun getMybatisBackend(name: String): Ret<MybatisBackend> {
        return getMybatisBackend(DuckDBClientKey(name))
    }

    /**
     * 关闭并移除 DuckDB 数据源 / Close and remove a DuckDB datasource.
     *
     * @param key DuckDB 客户端键 / DuckDB client key
     * @return 关闭结果，未注册时也成功 / Close result; succeeds when the key is not registered
    */
    @Synchronized
    fun close(key: DuckDBClientKey): Try {
        val dataSource = clients[key] ?: return ok
        return try {
            dataSource.close()
            clients.remove(key)
            ok
        } catch (e: Exception) {
            Failed(ErrorCode.ApplicationError, "关闭 DuckDB 数据源失败 / Failed to close DuckDB datasource")
        }
    }

    /**
     * 获取或创建 DuckDB 数据库连接 / Get or create a DuckDB database connection
     *
     * @param config DuckDB 配置 / DuckDB configuration
     * @return Ktorm 数据库实例，创建失败时返回 null / Ktorm database instance, or null if creation fails
    */
    @Synchronized
    operator fun invoke(config: DuckDBConfig): Database? {
        return getKtormBackend(config).value?.database
    }

    /**
     * 按键获取已注册的 DuckDB 数据库连接 / Get a registered DuckDB database connection by key
     *
     * @param key 客户端键（为 null 时返回第一个）/ Client key (returns first if null)
     * @return Ktorm 数据库实例，未找到时返回 null / Ktorm database instance, or null if not found
    */
    @Synchronized
    operator fun invoke(key: DuckDBClientKey? = null): Database? {
        val dataSource = if (key != null) {
            clients[key]
        } else {
            clients.values.firstOrNull()
        } ?: return null
        return try {
            Database.connect(dataSource, DuckDBKtormDialect)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * 按名称获取已注册的 DuckDB 数据库连接 / Get a registered DuckDB database connection by name
     *
     * @param name 客户端名称 / Client name
     * @return Ktorm 数据库实例，未找到时返回 null / Ktorm database instance, or null if not found
    */
    @Synchronized
    operator fun invoke(name: String): Database? {
        val dataSource = clients.entries.firstOrNull { it.key.name == name }?.value ?: return null
        return try {
            Database.connect(dataSource, DuckDBKtormDialect)
        } catch (e: Exception) {
            null
        }
    }
}
