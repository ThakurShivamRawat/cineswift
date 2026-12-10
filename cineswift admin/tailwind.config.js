/** @type {import('tailwindcss').Config} */
export default {
  content: [
    "./index.html",
    "./src/**/*.{js,ts,jsx,tsx}",
  ],
  theme: {
    extend: {
      colors: {
        obsidian: {
          DEFAULT: '#050505',
          dark: '#030303',
          card: '#0a0a0f',
          surface: '#111118',
          border: '#1f1f2a',
          hover: '#181824',
          muted: '#2a2a38',
        },
        admin: {
          red: '#e50914',
          crimson: '#f43f5e',
          purple: '#8b5cf6',
          violet: '#7c3aed',
          fuchsia: '#c026d3',
        }
      },
      fontFamily: {
        sans: ['Inter', 'system-ui', '-apple-system', 'BlinkMacSystemFont', 'Segoe UI', 'Roboto', 'sans-serif'],
      },
      animation: {
        'pulse-subtle': 'pulse 3s cubic-bezier(0.4, 0, 0.6, 1) infinite',
        'glow-pulse': 'glow 2.5s ease-in-out infinite alternate',
      },
      keyframes: {
        glow: {
          '0%': { boxShadow: '0 0 15px rgba(229, 9, 20, 0.2), 0 0 30px rgba(139, 92, 246, 0.15)' },
          '100%': { boxShadow: '0 0 25px rgba(229, 9, 20, 0.4), 0 0 50px rgba(139, 92, 246, 0.3)' },
        }
      }
    },
  },
  plugins: [],
}
