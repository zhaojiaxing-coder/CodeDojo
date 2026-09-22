/**
 * 端到端验证（真实浏览器）—— 可选执行，不进 CI。
 *
 * 为什么不做成 CI 里的常规步骤：它需要「本机 Chrome + 在跑的后端 + 已就绪的数据库
 * + 一个有题目和判题用例的题库」。CI 里要凑齐这些的代价远大于它带来的收益，
 * 而单测 + 契约测试（MSW + 真实抓包 fixture）已经覆盖了绝大部分逻辑。
 * 这个脚本的定位是**改动判题链路后的手工回归**，以及给「离线部署可用性」兜底。
 *
 * 依赖：playwright-core（不下载浏览器）+ 本机已安装的 Google Chrome。
 *
 * 用法：
 *   # 1) 起后端
 *   ./mvnw spring-boot:run
 *   # 2) 起前端 dev server（/api 会代理到 8080）
 *   pnpm dev
 *   # 3) 跑（默认连 http://localhost:5173）
 *   pnpm e2e
 *
 * 环境变量：
 *   BASE_URL            默认 http://localhost:5173
 *   E2E_USER / E2E_PASS 默认 contract_probe / Probe#20260910
 *   E2E_SKIP_OFFLINE=1  跳过离线模式检查
 *   E2E_SKIP_RESPONSIVE=1 跳过响应式检查
 *   E2E_NONOFFICIAL_SLUG  非官方用例场景的题目 slug；不设就跳过那一段。
 *                         需要该题在库里**只有非官方用例**（本机可用
 *                         convert-binary-search-tree-to-sorted-doubly-linked-list），
 *                         否则第一个用例反而是官方示例，徽章断言不成立。
 */

import { chromium } from 'playwright-core';

const BASE = process.env.BASE_URL || 'http://localhost:5173';
const USER = process.env.E2E_USER || 'contract_probe';
const PASS = process.env.E2E_PASS || 'Probe#20260910';
const SLUG = 'longest-substring-without-repeating-characters';
const TITLE = '无重复字符的最长子串';

const VALID_JAVA = `import java.util.*;
public class Main {
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        String s = sc.nextLine();
        System.out.println(s.length());
    }
}`;
const BROKEN_JAVA = 'public class Main { this is not java }';
/** 编译得过但一定错：恒定输出 0，用来撞上第一个用例 */
const WRONG_JAVA = `import java.util.*;
public class Main {
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        if (sc.hasNextLine()) sc.nextLine();
        System.out.println("0");
    }
}`;

let failures = 0;
let checks = 0;

function ok(label, cond, extra = '') {
  checks++;
  if (!cond) failures++;
  console.log(`${cond ? '✅' : '❌'} ${label}${extra ? ' — ' + extra : ''}`);
}

function section(title) {
  console.log(`\n\x1b[36m▸ ${title}\x1b[0m`);
}

async function login(page) {
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' });
  await page.getByLabel('用户名').fill(USER);
  await page.getByLabel('密码').fill(PASS);
  await page.getByRole('button', { name: /登录/ }).click();
  await page.waitForURL(/\/questions/, { timeout: 20000 });
}

/** 通过 Monaco 的 model 写入代码：逐字符打字会被自动补全括号破坏 */
async function setCode(page, text) {
  await page.waitForFunction(
    () => window.monaco && window.monaco.editor.getModels().length > 0,
    { timeout: 45000 },
  );
  await page.evaluate((code) => {
    window.monaco.editor.getModels()[0].setValue(code);
  }, text);
  await page.waitForTimeout(300);
}

async function waitVerdict(page) {
  await page.waitForFunction(
    () => {
      const element = document.querySelector('.r-verdict');
      return (
        element &&
        element.textContent &&
        !element.textContent.includes('判题中')
      );
    },
    { timeout: 90000 },
  );
  return page.locator('.r-verdict').first().innerText();
}

async function openProblem(page) {
  await page.goto(`${BASE}/questions/${SLUG}`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.stmt h1', { timeout: 20000 });
}

// ---------------------------------------------------------------- 主链路

async function mainFlow(browser) {
  section('主链路：登录 → 题库 → 开题 → 运行 → 提交');
  const page = await browser.newPage();
  const consoleErrors = [];
  page.on('console', (message) => {
    if (message.type() === 'error') consoleErrors.push(message.text());
  });
  page.on('pageerror', (e) => consoleErrors.push(`pageerror: ${e.message}`));

  await login(page);
  ok('登录后跳转题库', page.url().includes('/questions'));

  await page.waitForSelector('.p-row', { timeout: 20000 });
  ok('题库列表渲染', (await page.locator('.p-row').count()) > 0);

  await page.locator('.p-row').first().locator('button').first().click();
  await page.waitForTimeout(600);
  ok(
    '点收藏星标不触发导航（嵌套交互元素回归）',
    page.url().endsWith('/questions'),
    page.url(),
  );

  await openProblem(page);
  ok(
    '题目详情渲染',
    (await page.locator('.stmt h1').innerText()).includes(TITLE),
  );
  ok(
    '上一题/下一题渲染（后端 neighbors 接口）',
    (await page.getByRole('button', { name: /上一题/ }).count()) === 1 &&
      (await page.getByRole('button', { name: /下一题/ }).count()) === 1,
  );
  ok(
    '题面列表有序号点（移除 Tailwind preflight 的回归点）',
    (await page
      .locator('.problem-html ul')
      .first()
      .evaluate((element) => getComputedStyle(element).listStyleType)) ===
      'disc',
  );

  await setCode(page, VALID_JAVA);
  ok('official 模式出结果', (await runAndWait(page)) === '解答错误');
  ok(
    'official 模式逐用例展示',
    (await page.locator('.r-cases .r-case').count()) > 0,
  );

  await setCode(page, BROKEN_JAVA);
  ok('编译错误被判为 CE', (await runAndWait(page)) === '编译错误');
  const ceText = await page
    .locator('[data-testid="compile-error"]')
    .first()
    .innerText()
    .catch(() => '');
  ok(
    '编译错误原文可见（回归：原来只有一句红字）',
    ceText.includes('错误'),
    ceText.replace(/\s+/g, ' ').slice(0, 42),
  );
  ok(
    '编译错误用的是 CE 色调（红色），不是平台色',
    (
      (await page.locator('.r-verdict').first().getAttribute('class')) || ''
    ).includes('wa'),
  );

  await setCode(page, VALID_JAVA);
  await page.getByLabel('测试用例输入').fill('abcd');
  ok('单输入跑通显示为「运行成功」', (await runAndWait(page)) === '运行成功');
  ok(
    '「运行成功」是成功色 ac（回归：红色 OK）',
    (
      (await page.locator('.r-verdict').first().getAttribute('class')) || ''
    ).includes('ac'),
  );

  const javaModel = await page.evaluate(() =>
    window.monaco.editor.getModels()[0].getValue(),
  );
  await page.locator('.lang-select').selectOption('python');
  await page.waitForTimeout(2500);
  const pyModel = await page.evaluate(() =>
    window.monaco.editor.getModels()[0].getValue(),
  );
  ok('切语言换成该语言模板', pyModel !== javaModel && pyModel.length > 0);
  ok(
    '草稿状态可见且非失败',
    !(await page.locator('.hint').innerText()).includes('失败'),
  );

  await page.locator('.lang-select').selectOption('java');
  await page.waitForTimeout(3000);
  ok(
    '切回 Java 保留刚才的代码（flush 旧语言草稿）',
    (
      await page.evaluate(() => window.monaco.editor.getModels()[0].getValue())
    ).includes('Scanner'),
  );

  await setCode(page, VALID_JAVA);
  await page.getByRole('button', { name: '提交' }).click();
  const submitVerdict = await waitVerdict(page);
  ok('提交拿到终态判定', submitVerdict.length > 0, submitVerdict);
  const panel = await page.locator('.result').innerText();
  ok(
    '提交后不再暴露用例条数（没有 N/M 用例通过）',
    !/\d+\/\d+ 用例通过/.test(panel),
    panel.replace(/\s+/g, ' ').slice(0, 60),
  );
  ok(
    '用例总览条已移除（它唯一的用处是暴露「平台准备了多少条用例」）',
    (await page.locator('[data-testid="case-strip"]').count()) === 0,
  );
  if (submitVerdict === '通过') {
    ok('全通过只给判定与耗时，不展示任何用例内容', !panel.includes('已通过'));
  } else {
    ok('未通过给通过率百分比', /已通过 \d+% 的用例/.test(panel));
  }

  section('键盘无障碍');
  const splitter = page.locator('.splitter');
  await splitter.focus();
  ok(
    '分隔条可被键盘聚焦',
    await splitter.evaluate((element) => element === document.activeElement),
  );
  await page.keyboard.press('Home');
  await page.waitForTimeout(200);
  // 收起后整个 .tc-panel 被换成一条可点的恢复条（此前是高度 0 的空 div，
  // 鼠标用户没有恢复入口）。所以这里断言的是「面板消失 + 恢复入口出现」，
  // 不再是「面板高度为 0」。
  ok(
    'Home 收起用例面板，并留下恢复入口',
    (await page.locator('.tc-panel').count()) === 0 &&
      (await page.getByRole('button', { name: '展开测试用例面板' }).count()) ===
        1,
  );
  await page.keyboard.press('Enter');
  await page.waitForTimeout(200);
  ok(
    'Enter 恢复用例面板',
    (await page
      .locator('.tc-panel')
      .evaluate((element) => element.style.height)) === '130px',
  );

  const realErrors = consoleErrors.filter(
    (e) => !e.includes('favicon') && !e.includes('React DevTools'),
  );
  ok(
    '浏览器控制台无错误',
    realErrors.length === 0,
    realErrors.slice(0, 2).join(' | '),
  );

  await page.close();
}

async function runAndWait(page) {
  await page.getByRole('button', { name: '运行' }).click();
  return waitVerdict(page);
}

// ------------------------------------------ 非官方用例：内容下发 + 来源徽章

/**
 * 回归「非官方用例不再隐藏」：判题遇到第一个非 AC 就返回，所以只要交一个必错的程序，
 * 撞上的那一条就是第一个用例。这一段要证明的是它的**输入与期望确实下发了**，
 * 并且带出了来源徽章——旧实现这里会渲染成「（隐藏用例，不提供输入与期望输出）」。
 */
async function nonOfficialFlow(browser) {
  const slug = process.env.E2E_NONOFFICIAL_SLUG;
  section(`非官方用例：内容照常下发 + 来源徽章（${slug}）`);
  const page = await browser.newPage();
  await login(page);
  await page.goto(`${BASE}/questions/${slug}`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.stmt h1', { timeout: 20000 });
  await setCode(page, WRONG_JAVA);
  await page.getByRole('button', { name: '提交' }).click();
  const verdict = await waitVerdict(page);
  ok(
    '拿到终态判定，且不是通过',
    verdict.length > 0 && verdict !== '通过',
    verdict,
  );

  const badge = page.locator('[data-testid="case-source-badge"]').first();
  ok(
    '非官方用例打出来源徽章',
    (await badge.count()) > 0,
    await badge.innerText().catch(() => '（没有徽章）'),
  );
  const grid = await page
    .locator('.r-case.fail .r-grid')
    .first()
    .innerText()
    .catch(() => '');
  ok(
    '非官方用例的输入与期望随结果下发（没有占位符）',
    grid.length > 0 && !grid.includes('—'),
    grid.replace(/\s+/g, ' ').slice(0, 60),
  );
  await page.close();
}

// ---------------------------------------------------- 离线 / 内网可用性

async function offlineFlow(browser) {
  section('离线可用性：阻断一切外部请求后编辑器仍可用');
  const page = await browser.newPage();
  const blocked = [];
  await page.route('**/*', (route) => {
    const url = route.request().url();
    if (
      url.startsWith(BASE) ||
      url.startsWith('data:') ||
      url.startsWith('blob:')
    ) {
      return route.continue();
    }
    blocked.push(url);
    return route.abort();
  });
  const errors = [];
  page.on('pageerror', (e) => errors.push(e.message));

  await login(page);
  ok('离线状态：登录可用', true);

  await openProblem(page);
  let editorReady = true;
  try {
    await page.waitForFunction(
      () =>
        window.monaco &&
        window.monaco.editor.getModels().length > 0 &&
        document.querySelectorAll('.monaco-host textarea').length > 0,
      { timeout: 45000 },
    );
  } catch {
    editorReady = false;
  }
  ok('离线状态：Monaco 加载成功（曾永久停在 Loading…）', editorReady);

  if (editorReady) {
    await page.evaluate((code) => {
      window.monaco.editor.getModels()[0].setValue(code);
    }, VALID_JAVA);
    await page.getByLabel('测试用例输入').fill('abcd');
    ok('离线状态：运行拿到结果', (await runAndWait(page)) === '运行成功');
  }

  ok(
    '离线状态：没有发出任何外部请求',
    blocked.length === 0,
    `${blocked.length} 个`,
  );
  ok(
    '离线状态：无页面级 JS 错误',
    errors.length === 0,
    errors.slice(0, 2).join(' | '),
  );
  await page.close();
}

// ------------------------------------------------------------ 响应式

async function responsiveFlow(browser) {
  section('响应式：窄屏无横向溢出、两栏退化为上下、列表列对齐');
  const viewports = [
    { name: 'desktop-1440', width: 1440, height: 900 },
    { name: 'tablet-900', width: 900, height: 900 },
    { name: 'narrow-720', width: 720, height: 1000 },
    { name: 'phone-390', width: 390, height: 844 },
  ];

  for (const viewport of viewports) {
    const page = await browser.newPage({
      viewport: { width: viewport.width, height: viewport.height },
    });
    await login(page);
    await page.waitForSelector('.p-row', { timeout: 20000 });
    await page.waitForTimeout(400);

    const listOverflow = await page.evaluate(
      () => document.documentElement.scrollWidth - window.innerWidth,
    );

    // 列几何。这张列表过去是「表头 + 每行各一个 grid 容器」，列宽逐行漂移
    // （实测「难度」列 left 分布在 577..728）；改成原生表格后列宽对整张表算一次，
    // 表头与所有行的同列左边界必须一致。jsdom 不做布局、vitest 又是 css:false，
    // 所以这条只能在真实浏览器里量，任何「渲染出来了」式断言都挡不住它回退。
    // 必须在 openProblem 之前量——那之后就离开列表页了。
    const cols = await page.evaluate(() => {
      const head = [...document.querySelectorAll('.p-head > *')];
      const rows = [...document.querySelectorAll('.p-row')];
      return head.map((headCell, i) => {
        const cells = [headCell, ...rows.map((row) => row.children[i])].filter(
          (element) => element && element.getBoundingClientRect().width > 0,
        );
        const lefts = cells.map((element) =>
          Math.round(element.getBoundingClientRect().left),
        );
        return {
          col: i + 1,
          cells: cells.length,
          spread: Math.max(...lefts) - Math.min(...lefts),
        };
      });
    });
    const measured = cols.filter((column) => column.cells >= 3);
    ok(
      `${viewport.name} 列对齐：表头与每行同列左边界一致（≤1px）`,
      measured.length > 0 && measured.every((column) => column.spread <= 1),
      JSON.stringify(cols),
    );

    const heights = await page.evaluate(() =>
      [...document.querySelectorAll('.p-row')].map((row) =>
        Math.round(row.getBoundingClientRect().height),
      ),
    );
    ok(
      `${viewport.name} 行高一致（没有哪一行因标签换行被撑高）`,
      heights.length > 0 && Math.max(...heights) - Math.min(...heights) <= 1,
      `${Math.min(...heights)}~${Math.max(...heights)}px`,
    );

    const cellDisplay = await page.evaluate(
      () => getComputedStyle(document.querySelector('.p-row > *')).display,
    );
    ok(
      `${viewport.name} 单元格是真的 table-cell`,
      cellDisplay === 'table-cell',
      cellDisplay,
    );

    await openProblem(page);
    await page.waitForTimeout(1500);
    const detailOverflow = await page.evaluate(
      () => document.documentElement.scrollWidth - window.innerWidth,
    );
    const direction = await page.evaluate(
      () => getComputedStyle(document.querySelector('.wrap')).flexDirection,
    );

    ok(
      `${viewport.name} 无横向溢出（题库 ${listOverflow}px / 详情 ${detailOverflow}px）`,
      listOverflow <= 1 && detailOverflow <= 1,
    );
    if (viewport.width >= 1200)
      ok(`${viewport.name} 保持左右两栏`, direction === 'row');
    else ok(`${viewport.name} 退化为上下两段`, direction === 'column');

    await page.close();
  }
}

// ------------------------------------------------------------- 入口

const browser = await chromium
  .launch({ channel: 'chrome', headless: true })
  .catch((err) => {
    console.error(
      '无法启动 Chrome。本脚本用 playwright-core + 本机 Chrome（不下载浏览器），' +
        '请确认已安装 Google Chrome。\n原始错误：',
      err.message,
    );
    process.exit(2);
  });

try {
  await fetch(`${BASE}/`).catch(() => {
    throw new Error(
      `前端未在 ${BASE} 上运行，先执行 pnpm dev（或设置 BASE_URL）`,
    );
  });
} catch (err) {
  console.error(err.message);
  await browser.close();
  process.exit(2);
}

try {
  await mainFlow(browser);
  if (process.env.E2E_NONOFFICIAL_SLUG) await nonOfficialFlow(browser);
  if (process.env.E2E_SKIP_OFFLINE !== '1') await offlineFlow(browser);
  if (process.env.E2E_SKIP_RESPONSIVE !== '1') await responsiveFlow(browser);
} finally {
  await browser.close();
}

console.log(
  failures === 0
    ? `\n\x1b[32m全部通过（${checks} 项）\x1b[0m`
    : `\n\x1b[31m${failures}/${checks} 项失败\x1b[0m`,
);
process.exit(failures === 0 ? 0 : 1);
