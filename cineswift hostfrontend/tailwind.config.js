/** @type {import('tailwindcss').Config} */
export default {
  content: [
    "./index.html",
    "./src/**/*.{js,ts,jsx,tsx}",
  ],
  theme: {
    extend: {
      colors: {
        host: {
          bg: "#0A0D14",
          card: "#0F1420",
          cardHover: "#161D2E",
          border: "rgba(255, 255, 255, 0.08)",
          accent: "#10B981", // emerald
          primary: "#6366F1", // indigo
        }
      }
    },
  },
  plugins: [],
}
