/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  theme: {
    extend: {
      colors: {
        bg: '#f6f5f1',
        panel: '#fffefb',
        border: '#e9e7e0',
        text: '#262626',
        muted: '#6b7280',
        brand: '#2cbb5d',
        run: '#0a84ff',
        easy: '#00af9b',
        medium: '#ffb800',
        hard: '#ff375f',
        accepted: '#2cbb5d',
        wrong: '#ff375f',
        code: '#1f2430',
        'code-bg': '#fffefb',
      },
    },
  },
  plugins: [],
}
