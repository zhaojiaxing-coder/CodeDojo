import { Navigate, Outlet, Route, Routes } from 'react-router-dom';
import { isAuthenticated } from './api/client';
import NavBar from './components/NavBar';
import FavoritesPage from './pages/FavoritesPage';
import ListDetailPage from './pages/ListDetailPage';
import ListsPage from './pages/ListsPage';
import LoginPage from './pages/LoginPage';
import ProblemDetailPage from './pages/ProblemDetailPage';
import ProblemListPage from './pages/ProblemListPage';
import StatsPage from './pages/StatsPage';
import SubmissionsPage from './pages/SubmissionsPage';
import TagsPage from './pages/TagsPage';

function RequireAuth() {
  if (!isAuthenticated()) {
    return <Navigate to="/login" replace />;
  }
  return <Outlet />;
}

function Layout() {
  return (
    <>
      <NavBar />
      <Outlet />
    </>
  );
}

export default function AppRoutes() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route element={<RequireAuth />}>
        <Route element={<Layout />}>
          <Route path="/questions" element={<ProblemListPage />} />
          <Route path="/questions/:slug" element={<ProblemDetailPage />} />
          <Route path="/favorites" element={<FavoritesPage />} />
          <Route path="/tags" element={<TagsPage />} />
          <Route path="/submissions" element={<SubmissionsPage />} />
          <Route path="/stats" element={<StatsPage />} />
          <Route path="/lists" element={<ListsPage />} />
          <Route path="/lists/:id" element={<ListDetailPage />} />
        </Route>
      </Route>
      <Route path="*" element={<Navigate to="/questions" replace />} />
    </Routes>
  );
}
