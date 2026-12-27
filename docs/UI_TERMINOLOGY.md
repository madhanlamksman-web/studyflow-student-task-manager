# UI Terminology — real names for screen parts

When you tell AI to change a screen, use the real UI name.
AI understands fast and makes fewer mistakes.

| Madhan words | Real UI name | Where in StudyFlow | Copy-paste prompt |
|---|---|---|---|
| Gray disappearing text inside box | Placeholder | We removed it. Boxes stay blank, label only | "Remove placeholder text. Keep blank input with label only." |
| Dark layer behind popup | Overlay / Backdrop | Behind Add Task popup | "Clicking the overlay backdrop should close the modal." |
| Popup box in middle | Modal / Dialog | Add Task, Subjects, Privacy | "Open the task form in a modal dialog. Escape key closes it." |
| Popup sliding from bottom in phone | Bottom Sheet | More menu in phone | "Show More options as a bottom sheet on mobile." |
| Bottom menu in phone | Bottom Navigation | Home, Papers, AI, More | "Add aria-current to the active bottom navigation item." |
| Round + button floating | FAB (Floating Action Button) | Add task button in phone | "Add a FAB for Add Task above the bottom navigation." |
| Small message coming and going | Toast | "Task added" message | "Show a toast after saving. Do not use alert()." |
| Gray loading boxes | Skeleton Screen | Question paper search loading | "Show skeleton cards while papers load, with aria-busy." |
| Nothing here message | Empty State | No papers found | "Show a friendly empty state when no papers match." |
| Two-button switch College/School | Segmented Control | College / School switch in Papers | "Use a segmented control for College and School." |
| Small round label | Chip / Pill / Badge | Subject, year labels on paper card | "Show subject and year as chips on the paper card." |
| Top bar staying while scrolling | Sticky Header | Sidebar/top bar in phone | "Make the header sticky on mobile." |
| Blue outline when tab key pressed | Focus Ring | Keyboard navigation | "Add a visible focus-visible ring on buttons and inputs." |
| 9 dots menu | Waffle Menu | Not used in StudyFlow | "Add a waffle menu for app switching." |
| Side menu | Sidebar / Navigation Drawer | Left menu in laptop | "Keep role pages in the sidebar navigation." |
| Tabs like Papers/Practice/Quiz | Tabs | Question Bank tabs | "Use tabs for Papers, Practice and Mock Test." |

## StudyFlow UI rules

- Form boxes blank with labels only. No placeholder example text.
- Tap targets at least 44px, easy for phone fingers.
- Modal: Escape closes, focus moves inside, focus returns to the button that opened it.
- Loading: skeleton cards, not blank screen.
- Respect `prefers-reduced-motion` for users who dislike animation.
