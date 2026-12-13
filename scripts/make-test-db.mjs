// 테스트용 DB(worklog_test)를 새로 만든다.
// 기존 DB(worklog)에서 테이블 구조와 스키마 버전만 복사한다. 기존 DB는 읽기만 하고, 데이터는 가져오지 않는다.
// 접속 정보는 기존 앱(WorkLog)의 설정 파일에서 읽는다.
//
//   node scripts/make-test-db.mjs
//
// PostgreSQL의 psql, pg_dump가 PATH에 없으면 PG_BIN으로 폴더를 알려 준다.
import { execFileSync } from 'node:child_process'
import { existsSync, readFileSync, readdirSync } from 'node:fs'
import { join } from 'node:path'

const TEST_DB = 'worklog_test' // 이 이름의 DB만 지우고 만든다.

const configPath = join(process.env.APPDATA ?? '', 'WorkLog', 'config.json')
if (!existsSync(configPath)) throw new Error('기존 앱의 설정 파일을 찾을 수 없습니다.')
const db = { host: 'localhost', port: 5432, user: 'postgres', password: '', database: 'worklog', ...JSON.parse(readFileSync(configPath, 'utf8')).db }
if (db.database === TEST_DB) throw new Error('기존 DB의 이름이 테스트용 DB와 같습니다.')

function findBin() {
  if (process.env.PG_BIN) return process.env.PG_BIN
  const root = 'C:/Program Files/PostgreSQL'
  if (existsSync(root)) {
    const versions = readdirSync(root).filter((v) => existsSync(join(root, v, 'bin', 'pg_dump.exe'))).sort((a, b) => Number(b) - Number(a))
    if (versions[0]) return join(root, versions[0], 'bin')
  }
  return '' // PATH에서 찾는다.
}
const bin = findBin()
const env = { ...process.env, PGPASSWORD: String(db.password), PGCLIENTENCODING: 'UTF8' }
const connect = ['-h', db.host, '-p', String(db.port), '-U', db.user]
const run = (tool, args, input) =>
  execFileSync(bin ? join(bin, tool) : tool, [...connect, ...args], { env, input, maxBuffer: 256 * 1024 * 1024, stdio: ['pipe', 'pipe', 'inherit'] })
const psql = (database, args, input) => run('psql', ['-d', database, '-v', 'ON_ERROR_STOP=1', '-q', ...args], input)

psql('postgres', ['-c', `drop database if exists ${TEST_DB} with (force)`])
psql('postgres', ['-c', `create database ${TEST_DB}`])
psql(TEST_DB, [], run('pg_dump', ['--schema-only', '--no-owner', '--no-privileges', db.database]))
psql(TEST_DB, [], run('pg_dump', ['--data-only', '--table=schema_version', db.database]))

const tables = psql(TEST_DB, ['-At', '-c', "select count(*) from information_schema.tables where table_schema = 'public'"]).toString().trim()
const version = psql(TEST_DB, ['-At', '-c', 'select max(version) from schema_version']).toString().trim()
console.log(`${TEST_DB}: 테이블 ${tables}개, 스키마 버전 ${version}`)
