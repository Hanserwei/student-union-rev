# 导入导出压测

在后端仓库根目录运行。宿主机需要 Linux、JDK 25（含 `java`、`jcmd`、`jfr`）、Bash、Python 3.10+、`psql`、`curl`、`jq`、`unzip`、GNU coreutils、util-linux 及 Podman 或 Docker。Maven Wrapper 解析仓库锁定的 Fesod 及其传递依赖。脚本优先使用 Podman，可通过 `PERF_CONTAINER_ENGINE=docker` 选择 Docker。

## 十万行验收

```bash
scripts/benchmark/smoke.sh var/benchmark/smoke-100k
```

脚本构建 JAR 和两种样本，在新的 PostgreSQL 19.0-alpine 实例上执行 Flyway 迁移和造数。临时管理员经正常登录和 CSRF 握手提交任务。脚本下载并检查审计工作簿与错误回执，在数据库中核对 98,000 条有效采样，再停止 JVM 以写完 JFR。每次使用新的输出目录。退出时清理本轮容器、匿名数据卷和登录 Cookie。

| 产物 | 可核对的内容 |
| --- | --- |
| `samples/` | CSV、XLSX、行数、会员数、脏行基点和两份 SHA-256 |
| `seed.txt`、`import-db.txt` | 造数基线与有效写入行数 |
| `export-job.json`、`import-job.json` | 策略、起止时刻、耗时、处理及拒绝行数 |
| `audit.xlsx`、`errors.xlsx` | 十万条审计，含 1,000 个已转义的公式文本，以及 2,000 条有原行号的拒绝记录 |
| `run/metrics.csv` | 任务执行期间每秒采样，UTC 时间可与任务 JSON 对齐 |
| `run/gc.log`、`run/profile.jfr`、`run/jfr-summary.txt` | 整个应用生命周期的 GC、分配采样、停顿与虚拟线程固定事件 |
| `run/environment.txt` | CPU、可用核数、内存、内核、发行版、磁盘型号/旋转标志/挂载点、JDK 和 PostgreSQL 版本、镜像摘要、JAR 散列、Fesod 版本及启动参数 |

默认验收使用 512 MiB 堆、KEYSET、JDBC_BATCH 和 XLSX 输入。验收脚本将单表上限设为 50,001 行，以实际跨表核对行数。另一组策略或 CSV 输入可直接重跑。

```bash
PERF_HEAP=1g PERF_READ_STRATEGY=CURSOR PERF_WRITE_STRATEGY=PG_UNNEST PERF_INPUT_FORMAT=csv \
  scripts/benchmark/smoke.sh var/benchmark/smoke-cursor-unnest
```

## 梯度与起始状态

`db.sh seed 审计行数 [会员数]` 支持 10,000、100,000、500,000、1,000,000 和 2,000,000 行审计，会员数默认 100,000，可增至 1,000,000。生成器在一个事务内使用 `generate_series` 写入审计、有效账号、MEMBER 角色和 Telegram 绑定。审计按确定性散列分布在 2024 年的 365 个 UTC 自然日，包含角色数组、双语字段、UUID、每二十条一次的 96 项素材重排长 JSON，以及每百行一个公式文本。导出范围使用 `[2024-01-01, 2025-01-01)`，排除提交任务时新产生的审计。

偶数会员在 `speech_daily_stat` 已有 2024-01-01 零点的零值快照。导入首日会同时触发插入和较新快照更新。造数完成后执行 `VACUUM (ANALYZE)`。重跑使用相同参数、镜像摘要及新的工作目录。

`generate.sh 新目录 行数 [会员数 [脏行基点]]` 独立于数据库。会员数应与本轮 SQL 造数相同。每次用 256 MiB 堆和 1,000 行缓冲同时写出两个文件。以下命令生成同一组 10 万绑定可用的三档样本。

```bash
for rows in 100000 500000 1000000; do
  scripts/benchmark/generate.sh "var/benchmark/samples-$rows" "$rows" 100000 200
done
(cd var/benchmark/samples-1000000 && sha256sum -c SHA256SUMS)
```

有效 Telegram ID 从 7000000001 起连续取值。每轮遍历全部会员后推进一个统计日，28 日后循环。脏行数精确等于 `floor(行数 × 基点 / 10000)`。0 和 10000 分别表示全净和全脏。确定性置换将拒绝行分散到文件中，非法日期、负数、未绑定 ID 三类数量各相差至多一条。CSV 为 UTF-8，XLSX 的 ZIP 时间和工作簿创建时间固定，可在相同工具链下按散列复核。

`generate.sh` 的第五个参数是相对 2024-01-01 的起始日偏移，默认 0。混合实验的两个 50 万行文件分别传入 0、7，使用相同会员和拒绝行配额，写入不同统计日。

## 单独启动、采样与重置

```bash
bench=scripts/benchmark
export PERF_DB_PASSWORD=$(python3 -c 'import secrets; print(secrets.token_hex(24))')
export PERF_ADMIN_PASSWORD="Bench9$(python3 -c 'import secrets; print(secrets.token_hex(16))')"
./mvnw -q -DskipTests package
"$bench/db.sh" up
"$bench/start.sh" var/benchmark/run-01 1g &
launcher=$!
```

等本轮应用的 `/actuator/health` 返回 UP 后，准备数据并启动采样。设置 `PERF_ADMIN_PASSWORD` 会引导本地管理员 `perf_operator`。HTTP 登录和上传可复用 `smoke.sh` 中的调用。

```bash
"$bench/db.sh" seed 2000000 1000000
"$bench/generate.sh" var/benchmark/inputs-1m 1000000 1000000 200
"$bench/sample.py" var/benchmark/run-01 &
sampler=$!
# 在此提交任务并等候终态，再停止采样和 JVM。
kill -TERM "$sampler" && wait "$sampler"
kill -TERM "$launcher"
wait "$launcher" || test "$?" = 143
jfr summary var/benchmark/run-01/profile.jfr
```

固定采样次数可用 `sample.py 实验目录 --samples 60`。额外采样窗口用 `--output 另一文件.csv` 指定新文件。独立环境快照可在压测库运行时执行 `environment.sh 实验目录 > environment.txt`。

停止上轮 JVM 后，执行 `scripts/benchmark/db.sh reset` 一键替换带有压测标签的容器和匿名卷。用新实验目录启动应用执行迁移，再用同组参数造数。彻底结束时执行 `scripts/benchmark/db.sh down`。压测实例固定回环地址、独立库名和数据库角色，SQL 写入还会核对服务端实例标记。已有实验产物保留在 `var/benchmark/`。

## perf 配置

标准启动器仅向 JVM 传入压测配置，使用独立的工作目录与媒体根目录。`perf & !prod` 激活本机只读 Actuator 指标，使用内置 `/actuator/metrics`。数据库密码取自 `PERF_DB_PASSWORD`。

| 环境变量 | 默认值 | 含义 |
| --- | --- | --- |
| `PERF_DB_PORT` / `PERF_HTTP_PORT` | 55432 / 18080 | 本机 PostgreSQL / HTTP 端口 |
| `PERF_GC` | G1 | `G1`、`PARALLEL`、`ZGC`、`GEN_SHENANDOAH`。后两档分别使用 JDK 25 分代 ZGC 与分代 Shenandoah。`run.json` 和 `environment.txt` 保存实际传给 JVM 的 GC 参数 |
| `PERF_BENCHMARK_JAR` | `target/` 中的应用 JAR | 可指定实测归档里的 JAR。相对路径从仓库根目录解析，所有条件和环境快照共用同一文件 |
| `DB_POOL_MAX_SIZE` | 20 | Hikari 最大连接数，游标独占连接时需为进度事务留余量 |
| `PERF_READ_STRATEGY` / `PERF_FETCH_SIZE` | KEYSET / 2000 | CURSOR 预取或 KEYSET 页长 |
| `PERF_SHEET_ROWS` | 500000 | 每张表含表头的总行数，范围 2–1048576 |
| `PERF_WRITE_STRATEGY` / `PERF_BATCH_SIZE` | JDBC_BATCH / 2000 | JDBC_BATCH 或 PG_UNNEST 的每事务输入行数 |
| `PERF_EXPORT_CONCURRENCY` / `PERF_IMPORT_CONCURRENCY` | 2 / 1 | 两个方向的最大并发数 |
| `PERF_QUEUE_CAPACITY` | 4 | 每个方向的额外排队配额 |
| `PERF_UPLOAD_SIZE` / `PERF_REQUEST_SIZE` | 500MB / 510MB | 单文件及传输入站配额 / 完整 multipart 请求上限，请求须预留封装开销 |

## 指标口径

- `process_cpu_pct` 取 Linux 进程相邻两次采样的用户态与内核态 CPU 时间差，单核跑满为 100%。RSS 来自同一 PID 的驻留页数。所有 `*_bytes` 列以字节为单位。
- 堆占用取 Actuator `jvm.memory.used` 的 heap 聚合。采样开始时读取 heap 的 `availableTags` 并选择名称明确表示 old 或 tenured 的内存池。可识别的池名称见采样日志，缺少独立老年代读数时 CSV 留空。平台线程来自 `jvm.threads.live`，虚拟线程来自 JDK 25 的 `jcmd Thread.dump_to_file -format=json` 快照，包括已卸载的等待线程。各组均承担相同的快照开销，计数后删除原始线程栈。[JDK 25 虚拟线程观测](https://docs.oracle.com/en/java/javase/25/core/virtual-threads.html)
- `tmp_fs` 是承载 `/tmp` 的文件系统已用空间，含同卷其他进程。`jvm_tmp` 是本轮 JVM 在 `/tmp` 下私有子目录的已分配空间。`work` 是传输工作目录的已分配空间，包含任务内 POI scratch、上传原件和附件。三者分别记录当前值及截至该秒的观测峰值。短于采样间隔的尖峰可能落在两次读数之间。
- PostgreSQL 采样连接使用 `postgres` 库，按压测库过滤活跃、空闲和事务中空闲的客户端连接。`pg_xact_*`、`pg_temp_files` 和 `pg_temp_bytes` 为压测库累计计数，各阶段可取首尾差。`wal_bytes_since_start` 按隔离实例的 WAL 插入 LSN 相对采样开始时求字节差。
- `hikari_active`、`hikari_pending` 记录连接池借出和排队的瞬时数量。`hikari_usage_count` 与 `hikari_usage_total_seconds` 是已归还连接的累计借用次数和持有时间。PG CPU 来自隔离容器 cgroup v2 的 `usage_usec`，整个容器使用一颗逻辑 CPU 为 100%。
- `jvm_allocated_bytes_total` 来自应用 JVM 的本地 JMX `ThreadMXBean.TotalThreadAllocatedBytes`。相邻实测累计值和实际经过时间给出窗口分配速率，JDK 可能延迟记账。采样器在日志中标明缺失的观测源。
- CSV 按单调时钟对齐整秒并逐行刷新，保留实际 UTC 和经过秒数。采集失败会报错退出。JFR 基于 `profile` 预设抓取分配样本、GC 停顿，并将 `jdk.VirtualThreadPinned` 阈值设为 0 ms。可用 `jfr print --events jdk.VirtualThreadPinned run/profile.jfr` 检查具体事件。

## 复跑节点 5 的矩阵

从仓库根目录运行下列命令。每个条件都使用全新的工作目录与 PostgreSQL 数据卷。已存在的条件目录会阻止覆盖。全量复跑将保留下载的附件、GC 日志和完整 JFR，磁盘需求可用已归档目录的 `du -sh` 复核。

```bash
dest=var/benchmark/node5-replay
export PERF_BENCHMARK_JAR="$PWD/docs/benchmarks/fesod-import-export/runtime/student-union-backend-0.0.1-SNAPSHOT.jar"
python3 scripts/benchmark/matrix.py "$dest" --list
scripts/benchmark/smoke.sh "$dest/raw/smoke-g1"
PERF_GC=ZGC scripts/benchmark/smoke.sh "$dest/raw/smoke-zgc"
python3 scripts/benchmark/matrix.py "$dest"
# 图像重建使用 Python Matplotlib，每个点都来自原始采样或已记录的请求。
python3 scripts/benchmark/plot.py "$dest"
python3 scripts/benchmark/report.py "$dest"
```

在目标目录参数后追加一个或多个实验 ID 可单独复跑。矩阵按需调用 `generate.sh` 生成样本，复用时校验其 SHA-256。每个条件记录全部旋钮、造数结果、正常管理 API 返回的任务状态、服务端时间和下载校验。脚本为每次矩阵调用生成临时凭据，JFR 禁用初始环境变量和同机进程命令行事件。

`workload.py` 将提交前与最后任务终态轮询后的 UTC 时刻写入 `window.json`。下载及逐行核对在窗口外进行。`summarize.py 实验目录` 可从保留的 JFR、GC 日志、CSV 和任务 JSON 重建单次汇总，`report.py 归档根目录` 从各次汇总重建对照表。同一个 case 的 `jobs/` 保留导出成品或原始错误回执，`verification.json` 记录字节数、SHA-256 以及实际核对的行数。传统全量对照的 SQL、List 和非流式 `XSSFWorkbook` 在 `LegacyAuditExcel.java` 中，可用 `legacy-heap.sh --self-test` 单独验证编码入口。

A 组下载使用 curl 的 `time_starttransfer` 记录首字节时间，`verification.json` 保存原始 `--write-out` 输出。E 和 F3 以 30 RPS 开环运行，按计划到达时间区分预热请求和业务窗口，保留 HTTP 响应延迟、客户端排队时间及从计划到达至完成的延迟。

C 组在任务放行前与最后终态后分别记录 PostgreSQL 插入 LSN、对应字节位置及数据库 UTC，见 `wal-before.json` 和 `wal-after.json`。其他组的 WAL 取完整包围任务窗口的两次真实采样之差。采样速率的分母为相应两行时间戳之差。

归档中旧驱动的 `verification.json` 如果没有 `ttfb_source`，其中的 `ttfb_seconds` 记录客户端读完 HTTP 响应头的时刻。A 的正式对照只使用带 `curl time_starttransfer` 标记的下载记录。`jfr-pinned.txt` 涵盖整个 JVM 生命周期，`summary.json` 中的固定次数、累计时长与热点按 `window.json` 的业务窗口筛选。
