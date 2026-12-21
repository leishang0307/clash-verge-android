import { createContext, useContext } from 'react'

export interface MobileNavContextValue {
  isCompact: boolean
  openDrawer: () => void
  closeDrawer: () => void
}

export const MobileNavContext = createContext<MobileNavContextValue>({
  isCompact: false,
  openDrawer: () => {},
  closeDrawer: () => {},
})

export const useMobileNav = () => useContext(MobileNavContext)
