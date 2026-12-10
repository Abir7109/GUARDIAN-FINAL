import type { Config } from "tailwindcss";

const config: Config = {
  darkMode: "class",
  content: ["./src/**/*.{js,ts,jsx,tsx,mdx}"],
  theme: {
    extend: {
      colors: {
        obsidian: "#E8ECE7",
        charcoal: "#1F2421",
        card: "rgba(255, 255, 255, 0.64)",
        elevated: "rgba(255, 255, 255, 0.78)",
        sage: {
          DEFAULT: "#5F7562",
          muted: "#7E9680",
          soft: "#D8E2D7",
        },
        olive: {
          DEFAULT: "#6A7058",
          soft: "#E6E8DF",
        },
        lime: {
          guardian: "#5F7562",
          muted: "#7E9680",
        },
      },
    },
  },
  plugins: [],
};

export default config;
