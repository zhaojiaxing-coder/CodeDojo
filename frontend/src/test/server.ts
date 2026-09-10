import { setupServer } from 'msw/node';

/**
 * MSW server：拦截真实 `fetch`，让测试跑在「HTTP + JSON + 状态码」这一层，
 * 而不是把 `api/*.ts` mock 掉。
 *
 * 为什么重要：原来的 api 层测试直接断言「我拼出了什么 URL / body」，
 * 与实现同构——前端对后端返回的**理解**完全没被覆盖，所以
 * 「`Verdict` 缺 `'OK'` 导致红色 OK」「`RunResult` 幻影字段」这类真实契约错位
 * 在 18 个全绿的测试里一个都没抓到。
 *
 * fixture 不是手写的，是 `tools/capture-frontend-contract.sh` 从真跑的后端抓下来的。
 * 默认不注册任何 handler：任何未被显式 mock 的请求都会报错，避免测试静默打真后端。
 */
export const server = setupServer();
