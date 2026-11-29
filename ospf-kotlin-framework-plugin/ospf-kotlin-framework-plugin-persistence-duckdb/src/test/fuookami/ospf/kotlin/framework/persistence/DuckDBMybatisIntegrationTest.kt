/** DuckDB MyBatis integration tests / DuckDB MyBatis 集成测试 */
package fuookami.ospf.kotlin.framework.persistence

import java.nio.file.Path
import java.util.UUID
import com.baomidou.mybatisplus.annotation.IdType
import com.baomidou.mybatisplus.annotation.TableField
import com.baomidou.mybatisplus.annotation.TableId
import com.baomidou.mybatisplus.annotation.TableName
import com.baomidou.mybatisplus.core.mapper.BaseMapper
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import fuookami.ospf.kotlin.utils.functional.*
import fuookami.ospf.kotlin.math.Trivalent
import fuookami.ospf.kotlin.math.symbol.expression.*
import fuookami.ospf.kotlin.framework.persistence.expression.MybatisRepository
import fuookami.ospf.kotlin.framework.persistence.expression.NullsOrder
import fuookami.ospf.kotlin.framework.persistence.expression.SortBy
import fuookami.ospf.kotlin.framework.persistence.expression.UpdateAssignments
import fuookami.ospf.kotlin.framework.persistence.expression.translator.MybatisColumnNameResolver
import fuookami.ospf.kotlin.framework.persistence.mybatis.MybatisDialect
import fuookami.ospf.kotlin.framework.persistence.mybatis.MybatisSession

class DuckDBMybatisIntegrationTest {
    @TableName("duck_records")
    class Record(
        @field:TableId(value = "id", type = IdType.INPUT)
        var id: Int = 0,
        @field:TableField(value = "display_name")
        var displayName: String? = null,
        var status: String? = null,
        var score: Int? = null
    )

    interface RecordMapper : BaseMapper<Record>

    private class RecordRepository(
        mapper: RecordMapper
    ) : MybatisRepository<Record, RecordMapper>(
        mapper = mapper,
        resolveColumnName = MybatisColumnNameResolver { path ->
            when (path.substringAfterLast(".")) {
                "id" -> "id"
                "displayName" -> "display_name"
                "status" -> "status"
                "score" -> "score"
                else -> null
            }
        },
        dialect = MybatisDialect.DuckDB
    )

    @TempDir
    lateinit var tempDirectory: Path

    private lateinit var clientKey: DuckDBClientKey
    private var session: MybatisSession<Record, RecordMapper>? = null

    @BeforeEach
    fun setUp() {
        clientKey = DuckDBClientKey("mybatis-${UUID.randomUUID()}")
    }

    @AfterEach
    fun tearDown() {
        session?.close()
        if (this::clientKey.isInitialized) {
            assertTrue(DuckDB.close(clientKey).ok)
        }
    }

    @Test
    fun repositoryAndScopedMapperExecuteAgainstDuckDB() {
        val backend = value(
            DuckDB.initMybatis {
                name = clientKey.name
                url = tempDirectory.resolve("mybatis.duckdb").toString()
                maxTotal = 4
                maxIdle = 4
            }
        )
        assertEquals("DuckDB", backend.dialect.name)
        assertEquals("DuckDB", value(DuckDB.getMybatisBackend(clientKey)).dialect.name)

        val jdbc = value(DuckDB.getJdbcClient(clientKey))
        jdbc.client.sql(
            "CREATE TABLE duck_records (" +
                "id INTEGER NOT NULL PRIMARY KEY, " +
                "display_name VARCHAR NULL, " +
                "status VARCHAR NULL, " +
                "score INTEGER NULL)"
        ).update()

        session = value(backend.openSession<Record, RecordMapper>(RecordMapper::class.java))
        val mapper = value(session!!.mapper())
        assertEquals(1, mapper.insert(Record(1, "Ada", "active", 10)))
        assertEquals(1, mapper.insert(Record(2, "Bob", "active", 20)))
        assertEquals(1, mapper.insert(Record(3, null, "pending", null)))
        assertEquals(1, mapper.insert(Record(4, "Cora", "pending", 30)))

        val repository = RecordRepository(mapper)
        val active = equal("status", "active")
        assertEquals(4L, value(repository.count(BooleanConstant(Trivalent.True))))
        assertEquals(2L, value(repository.count(active)))
        assertEquals(
            listOf(2, 4),
            value(
                repository.find(
                    BooleanConstant(Trivalent.True),
                    SortBy.asc("displayName", NullsOrder.NullsLast),
                    limit = 2,
                    offset = 1
                )
            ).map { it.id }
        )
        assertEquals(
            listOf(2, 4, 3),
            value(
                repository.find(
                    BooleanConstant(Trivalent.True),
                    SortBy.asc("displayName", NullsOrder.NullsLast),
                    limit = null,
                    offset = 1
                )
            ).map { it.id }
        )
        assertEquals(
            1,
            value(
                repository.update(
                    equal("id", 1),
                    UpdateAssignments.set("status", "updated").thenSetNull("score")
                )
            )
        )
        val updated = value(repository.find(equal("id", 1))).single()
        assertEquals("updated", updated.status)
        assertEquals(null, updated.score)
        assertEquals(2, value(repository.delete(equal("status", "pending"))))
        value(session!!.commit())
        value(session!!.close())
        session = null

        session = value(backend.openSession<Record, RecordMapper>(RecordMapper::class.java))
        val reopenedMapper = value(session!!.mapper())
        assertEquals(2L, reopenedMapper.selectCount(null))
        assertEquals("updated", reopenedMapper.selectById(1)?.status)
    }

    private fun equal(path: String, value: Any): BooleanExpression {
        return Comparison(
            ComparisonOperator.Eq,
            ScalarReference<Any>(PropertyPath.parse(path)),
            ScalarConstant(value)
        )
    }

    private fun <T> value(result: Ret<T>): T {
        return when (result) {
            is Ok -> result.value
            is Failed -> throw AssertionError(result.error.message)
            is Fatal -> throw AssertionError(result.errors.joinToString { it.message })
        }
    }
}
