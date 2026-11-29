import type { Metadata } from 'next';
import './globals.css';

export const metadata: Metadata = { title: 'FlashSeat — Be there.', description: 'Discover live events and reserve your seat.' };
export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return <html lang="en"><body>{children}</body></html>;
}
