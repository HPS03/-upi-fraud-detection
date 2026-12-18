import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'

type Theme = 'dark' | 'light'
const ThemeContext = createContext<{ theme: Theme; toggle: () => void }>({ theme: 'dark', toggle: () => {} })

export function ThemeProvider({ children }: { children: ReactNode }) {
  const [theme, setTheme] = useState<Theme>(() =>
    document.documentElement.classList.contains('dark') ? 'dark' : 'light')
  useEffect(() => {
    document.documentElement.classList.toggle('dark', theme === 'dark')
    try { localStorage.setItem('theme', theme) } catch { /* ignore */ }
  }, [theme])
  return (
    <ThemeContext.Provider value={{ theme, toggle: () => setTheme(t => (t === 'dark' ? 'light' : 'dark')) }}>
      {children}
    </ThemeContext.Provider>
  )
}

export const useTheme = () => useContext(ThemeContext)

/** Reads a CSS custom property, for chart libraries that need concrete colour strings. */
export function cssVar(name: string): string {
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim()
}

export interface ChartColors {
  ink: string; ink2: string; ink3: string; line: string; axis: string; surface: string; surface2: string
  series1: string; series2: string; series3: string
  risk: Record<'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL', string>
}

/** Concrete colours for SVG chart attributes, re-read whenever the theme flips. */
export function useChartColors(): ChartColors {
  const { theme } = useTheme()
  const [colors, setColors] = useState<ChartColors>(read)
  useEffect(() => setColors(read()), [theme])
  return colors
}

function read(): ChartColors {
  return {
    ink: cssVar('--ink'), ink2: cssVar('--ink-2'), ink3: cssVar('--ink-3'), line: cssVar('--line'), axis: cssVar('--axis'),
    surface: cssVar('--surface'), surface2: cssVar('--surface-2'),
    series1: cssVar('--series-1'), series2: cssVar('--series-2'), series3: cssVar('--series-3'),
    risk: { LOW: cssVar('--good'), MEDIUM: cssVar('--warning'), HIGH: cssVar('--serious'), CRITICAL: cssVar('--critical') },
  }
}
