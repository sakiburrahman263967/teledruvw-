import React from 'react';

interface WaterBackgroundProps {
  reduceMotion: boolean;
}

export const WaterBackground: React.FC<WaterBackgroundProps> = ({ reduceMotion }) => {
  return (
    <div className={`water-bg${reduceMotion ? ' reduced' : ''}`} aria-hidden="true">
      <svg
        className="water-wave-layer water-wave-1"
        viewBox="0 0 1440 220"
        preserveAspectRatio="none"
      >
        <defs>
          <linearGradient id="waveGrad1" x1="0%" y1="0%" x2="100%" y2="0%">
            <stop offset="0%" stopColor="#4A90E2" />
            <stop offset="50%" stopColor="#6EC6FF" />
            <stop offset="100%" stopColor="#4A90E2" />
          </linearGradient>
        </defs>
        <path
          fill="url(#waveGrad1)"
          d="M0,128 C180,190 360,60 540,120 C720,180 900,55 1080,120 C1260,185 1350,95 1440,128 L1440,220 L0,220 Z"
        />
      </svg>
      <svg
        className="water-wave-layer water-wave-2"
        viewBox="0 0 1440 220"
        preserveAspectRatio="none"
      >
        <defs>
          <linearGradient id="waveGrad2" x1="0%" y1="0%" x2="100%" y2="0%">
            <stop offset="0%" stopColor="#6EC6FF" />
            <stop offset="50%" stopColor="#2563EB" />
            <stop offset="100%" stopColor="#6EC6FF" />
          </linearGradient>
        </defs>
        <path
          fill="url(#waveGrad2)"
          d="M0,150 C200,85 400,200 600,138 C800,76 1000,192 1200,132 C1320,96 1380,135 1440,150 L1440,220 L0,220 Z"
        />
      </svg>
    </div>
  );
};
