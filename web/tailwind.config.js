/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  theme: {
    extend: {
      colors: {
        seed: {
          DEFAULT: '#1F6F3F',
          dark: '#0F4A24',
          light: '#A6F2C2',
        },
        income: '#1B873F',
        expense: '#B3261E',
        warning: {
          DEFAULT: '#B45309',
          light: '#FEF3C7',
        },
        surface: {
          DEFAULT: '#FBFDF8',
          variant: '#DDE5DB',
        },
      },
      fontFamily: {
        // Bengali numerals render correctly in the system font stack.
        sans: ['Inter', 'Noto Sans Bengali', 'system-ui', 'sans-serif'],
      },
    },
  },
  plugins: [],
};