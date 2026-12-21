import { MenuRounded } from '@mui/icons-material'
import { Box, IconButton, Typography } from '@mui/material'
import { useTheme } from '@mui/material/styles'
import React, { ReactNode } from 'react'

import { useMobileNav } from '@/components/layout/mobile-nav-context'

import { BaseErrorBoundary } from './base-error-boundary'

interface Props {
  title?: React.ReactNode // the page title
  header?: React.ReactNode // something behind title
  contentStyle?: React.CSSProperties
  children?: ReactNode
  full?: boolean
}

export const BasePage: React.FC<Props> = (props) => {
  const { title, header, contentStyle, full, children } = props
  const theme = useTheme()
  const { isCompact, openDrawer } = useMobileNav()

  const isDark = theme.palette.mode === 'dark'

  return (
    <BaseErrorBoundary>
      <div className="base-page">
        <header data-tauri-drag-region="true" style={{ userSelect: 'none' }}>
          <Box
            sx={{
              display: 'flex',
              alignItems: 'center',
              minWidth: 0,
              gap: 0.5,
            }}
          >
            {isCompact && (
              <IconButton
                edge="start"
                size="small"
                color="inherit"
                aria-label="Open navigation menu"
                onClick={openDrawer}
                sx={{ mr: 0.5 }}
              >
                <MenuRounded />
              </IconButton>
            )}
            <Typography
              noWrap
              sx={{ fontSize: isCompact ? '18px' : '20px', fontWeight: '700' }}
              data-tauri-drag-region="true"
            >
              {title}
            </Typography>
          </Box>

          {header}
        </header>

        <div
          className={full ? 'base-container no-padding' : 'base-container'}
          style={{ backgroundColor: isDark ? '#1e1f27' : '#ffffff' }}
        >
          <section
            style={{
              backgroundColor: isDark ? '#1e1f27' : 'var(--background-color)',
            }}
          >
            <div className="base-content" style={contentStyle}>
              {children}
            </div>
          </section>
        </div>
      </div>
    </BaseErrorBoundary>
  )
}
