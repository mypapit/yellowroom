#!/bin/bash
# Runs a Blender script with the separate profile that holds MPFB
BLENDER_USER_RESOURCES="${BLENDER_USER_RESOURCES:?set this to the Blender profile folder that holds MPFB}" "/c/Program Files/Blender Foundation/Blender 5.3/blender.exe" -b -P "$@" 2>&1 | grep -vE "INFO|^$|Fra:|^OBJ|Saved:|Time:"
