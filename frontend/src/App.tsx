import { BrowserRouter } from 'react-router-dom';
import { ToastProvider } from './components/Toast';
import AppRoutes from './router';

export default function App() {
  return (
    <BrowserRouter>
      <ToastProvider>
        <AppRoutes />
      </ToastProvider>
    </BrowserRouter>
  );
}
