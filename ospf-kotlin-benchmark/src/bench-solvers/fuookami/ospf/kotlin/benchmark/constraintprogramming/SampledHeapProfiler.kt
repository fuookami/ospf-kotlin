package fuookami.ospf.kotlin.benchmark.constraintprogramming

import java.lang.management.ManagementFactory
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.LockSupport
import org.openjdk.jmh.infra.BenchmarkParams
import org.openjdk.jmh.infra.IterationParams
import org.openjdk.jmh.profile.InternalProfiler
import org.openjdk.jmh.results.AggregationPolicy
import org.openjdk.jmh.results.IterationResult
import org.openjdk.jmh.results.Result
import org.openjdk.jmh.results.ScalarResult

/** JMH profiler for sampled peak Java heap usage during each iteration. */
class SampledHeapProfiler : InternalProfiler {
    private val memory = ManagementFactory.getMemoryMXBean()
    private val sampling = AtomicBoolean()
    private val peakBytes = AtomicLong()
    @Volatile
    private var sampler: Thread? = null

    override fun getDescription(): String = "Samples peak Java heap usage every 0.1 ms"

    override fun beforeIteration(benchmarkParams: BenchmarkParams, iterationParams: IterationParams) {
        peakBytes.set(memory.heapMemoryUsage.used)
        sampling.set(true)
        sampler = Thread({
            while (sampling.get()) {
                recordPeak()
                LockSupport.parkNanos(100_000L)
            }
        }, "jmh-sampled-heap-profiler").apply {
            isDaemon = true
            start()
        }
    }

    override fun afterIteration(
        benchmarkParams: BenchmarkParams,
        iterationParams: IterationParams,
        iterationResult: IterationResult
    ): Collection<Result<*>> {
        sampling.set(false)
        try {
            sampler?.join()
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        sampler = null
        recordPeak()
        return listOf(ScalarResult("heap.peak.sampled", peakBytes.get().toDouble(), "bytes", AggregationPolicy.MAX))
    }

    private fun recordPeak() {
        val used = memory.heapMemoryUsage.used
        peakBytes.updateAndGet { current -> maxOf(current, used) }
    }
}
