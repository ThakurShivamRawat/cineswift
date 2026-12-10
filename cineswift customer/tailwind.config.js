/** @type {import('tailwindcss').Config} */
export default {
  content: [
    "./index.html",
    "./src/**/*.{js,ts,jsx,tsx}",
  ],
  theme: {
    extend: {
      fontFamily: {
        sans: ['Inter', 'system-ui', '-apple-system', 'BlinkMacSystemFont', 'Segoe UI', 'Roboto', 'sans-serif'],
      },
      colors: {
        cinema: {
          darkest: '#0A0D14',
          dark: '#0F1420',
          surface: '#161D2F',
          card: '#121826',
        },
      },
    },
  },
  plugins: [],
};
