import { Suspense, lazy } from 'react';
import { Navigate, Outlet, Route, Routes } from 'react-router-dom';
import { isAdmin, isAuthenticated } from './api/client';
import ErrorBoundary from './components/ErrorBoundary';
import NavBar from './components/NavBar';
import { useUnauthorizedRedirect } from './hooks/useUnauthorizedRedirect';

/**
 * 路由级代码分割：原来 9 个页面全部打进**单个** chunk（约 283 KB），
 * 打开登录页也要下载整个题库页 + 统计页 + 编辑器工作区的代码。
 * 现在每个页面按需加载，并用 Suspense 给出统一的加载态。
 */
const DailyPage = lazy(() => import('./pages/DailyPage'));
const AdminCasesPage = lazy(() => import('./pages/AdminCasesPage'));
const AdminSubmissionsPage = lazy(() => import('./pages/AdminSubmissionsPage'));
const FavoritesPage = lazy(() => import('./pages/FavoritesPage'));
const ListDetailPage = lazy(() => import('./pages/ListDetailPage'));
const ListsPage = lazy(() => import('./pages/ListsPage'));
const LoginPage = lazy(() => import('./pages/LoginPage'));
const ProblemDetailPage = lazy(() => import('./pages/ProblemDetailPage'));
const QuestionCatalogPage = lazy(() => import('./pages/QuestionCatalogPage'));
const StatsPage = lazy(() => import('./pages/StatsPage'));
const SolutionsPage = lazy(() => import('./pages/SolutionsPage'));
const SubmissionDetailPage = lazy(() => import('./pages/SubmissionDetailPage'));
const SubmissionsPage = lazy(() => import('./pages/SubmissionsPage'));
const TagsPage = lazy(() => import('./pages/TagsPage'));

function PageFallback() {
  return <div className="loading">加载中…</div>;
}

function RequireAuth() {
  if (!isAuthenticated()) {
    return <Navigate to="/login" replace />;
  }
  return <Outlet />;
}

function RequireAdmin() {
  // 前端只负责收起入口；每个管理接口后端都有 @PreAuthorize('hasRole(ADMIN)')
  if (!isAdmin()) {
    return <Navigate to="/questions" replace />;
  }
  return <Outlet />;
}

function Layout() {
  // 401 统一出口：JWT 过期时清 token + 跳登录，避免页面永久空白
  useUnauthorizedRedirect();
  return (
    <>
      <NavBar />
      <ErrorBoundary>
        <Suspense fallback={<PageFallback />}>
          <Outlet />
        </Suspense>
      </ErrorBoundary>
    </>
  );
}

function LoginRoute() {
  return (
    <ErrorBoundary>
      <Suspense fallback={<PageFallback />}>
        <LoginPage />
      </Suspense>
    </ErrorBoundary>
  );
}

export default function AppRoutes() {
  return (
    <Routes>
      <Route path="/login" element={<LoginRoute />} />
      <Route element={<RequireAuth />}>
        <Route element={<Layout />}>
          <Route path="/questions" element={<QuestionCatalogPage />} />
          <Route path="/daily" element={<DailyPage />} />
          <Route path="/questions/:slug" element={<ProblemDetailPage />} />
          <Route
            path="/questions/:slug/solutions"
            element={<SolutionsPage />}
          />
          <Route path="/favorites" element={<FavoritesPage />} />
          <Route path="/tags" element={<TagsPage />} />
          <Route path="/submissions" element={<SubmissionsPage />} />
          <Route path="/submissions/:id" element={<SubmissionDetailPage />} />
          <Route path="/stats" element={<StatsPage />} />
          <Route path="/lists" element={<ListsPage />} />
          <Route path="/lists/:id" element={<ListDetailPage />} />
          <Route element={<RequireAdmin />}>
            <Route path="/admin/cases" element={<AdminCasesPage />} />
            <Route
              path="/admin/submissions"
              element={<AdminSubmissionsPage />}
            />
          </Route>
        </Route>
      </Route>
      <Route path="*" element={<Navigate to="/questions" replace />} />
    </Routes>
  );
}
