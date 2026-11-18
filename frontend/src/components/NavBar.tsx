import { useState } from 'react';
import { Link, NavLink, useNavigate } from 'react-router-dom';
import { clearToken, getUsername, isAdmin } from '../api/client';

export default function NavBar() {
  const navigate = useNavigate();
  const [query, setQuery] = useState('');
  const username = getUsername();

  function submitSearch() {
    const trimmedQuery = query.trim();
    void navigate(
      trimmedQuery
        ? `/questions?search=${encodeURIComponent(trimmedQuery)}`
        : '/questions',
    );
  }

  return (
    <div className="nav">
      <Link className="logo" to="/questions">
        <span className="mark">A</span>
        <span>CodeDojo</span>
      </Link>
      <div className="links">
        <NavLink to="/questions">题库</NavLink>
        <NavLink to="/daily">每日一题</NavLink>
        <NavLink to="/lists">题单</NavLink>
        <NavLink to="/submissions">提交记录</NavLink>
        <NavLink to="/favorites">收藏</NavLink>
        <NavLink to="/tags">标签</NavLink>
        <NavLink to="/stats">统计</NavLink>
        {isAdmin() && (
          <>
            <NavLink to="/admin/cases">用例审核</NavLink>
            <NavLink to="/admin/submissions">提交运维</NavLink>
          </>
        )}
      </div>
      <div className="spacer" />
      <input
        className="search"
        placeholder="搜索题目 / 标签 …"
        aria-label="搜索题目或标签"
        value={query}
        onChange={(e) => setQuery(e.target.value)}
        onKeyDown={(e) => {
          if (e.key === 'Enter') submitSearch();
        }}
      />
      <span className="avatar">{username.slice(0, 1).toUpperCase()}</span>
      <button
        className="logout"
        type="button"
        onClick={() => {
          clearToken();
          void navigate('/login');
        }}
      >
        退出
      </button>
    </div>
  );
}
